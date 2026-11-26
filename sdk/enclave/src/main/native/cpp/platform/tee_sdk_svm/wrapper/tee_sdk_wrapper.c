// Licensed to the Apache Software Foundation (ASF) under one
// or more contributor license agreements.  See the NOTICE file
// distributed with this work for additional information
// regarding copyright ownership.  The ASF licenses this file
// to you under the Apache License, Version 2.0 (the
// "License"); you may not use this file except in compliance
// with the License.  You may obtain a copy of the License at
//
//   http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing,
// software distributed under the License is distributed on an
// "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
// KIND, either express or implied.  See the License for the
// specific language governing permissions and limitations
// under the License.

#include <errno.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <sgx_trts.h>
#include <sgx_spinlock.h>

#include <graal_isolate.h>
#include <enc_environment.h>
#include <enc_exported_symbol.h>

#include "tee_sdk_symbol.h"
#include "tee_sdk_wrapper.h"

typedef int (*enclave_calling_stub)(uint64_t isolate, enc_data_t* input, enc_data_t* output, callbacks_t* callback);

/* The enclave hosts a single isolate. In-enclave threads need it before SVM attaches them. */
static graal_isolate_t* g_isolate = NULL;

/**
 * Allocate memory in the host and copy data from the enclave to it. The host chooses the address,
 * so refuse anything that is not entirely outside the enclave.
 */
char* alloc_memory_from_host(char* src, int len) {
    int flag = -1;
    char* ptr = NULL;
    if (len < 0) { return NULL; }
    if (ocall_malloc(&flag, (size_t)len, (void*)&ptr) != SGX_SUCCESS || flag != 0x0) { return NULL; }
    if (ptr == NULL || !sgx_is_outside_enclave(ptr, (size_t)len)) { return NULL; }
    memcpy(ptr, src, (size_t)len);
    return ptr;
}

void tee_sdk_exception_callback(char* err_msg, char* stack_trace, char* exception_name) {
    printf("err_msg=%s\n", err_msg);
    printf("stack_trace=%s\n", stack_trace);
    printf("exception_name=%s\n", exception_name);
}

int tee_sdk_random(void* data, long size) {
    return (int)sgx_read_rand(data, (size_t)size);
}

/**
 * In-enclave entropy for NativePRNGSubstitutions.readFully(), called via @CFunction(NO_TRANSITION).
 * Returns 0 on success (SGX_SUCCESS), non-zero sgx_status_t otherwise.
 */
int tee_sdk_enclave_read_rand(void* data, int size) {
    if (data == NULL || size <= 0) {
        return -1;
    }
    return (int)sgx_read_rand((unsigned char*)data, (size_t)size);
}

/* Shared ECALL callback pointers */
static callbacks_t g_callbacks = {
    .exception_handler = &tee_sdk_exception_callback,
    .memcpy_char_pointer = &alloc_memory_from_host,
    .get_random_number = &tee_sdk_random,
};

int enclave_svm_isolate_create(void* isolate, void* isolateThread, int flag, char* args) {
    graal_isolate_t* isolate_t;
    graal_isolatethread_t* thread_t;

    // Set graal_create_isolate_params_t param as NULL
    enable_trace_symbol_calling = flag;
    int argc = 2;
    char* parameters[2];
    parameters[0] = NULL;
    parameters[1] = args;
    int ret = create_isolate_with_params(argc, parameters, &isolate_t, &thread_t);
    if (ret == 0) { g_isolate = isolate_t; }
    *(uint64_t*)isolate = (uint64_t)isolate_t;
    *(uint64_t*)isolateThread = (uint64_t)thread_t;
    return ret;
}

/**
 * Tear the isolate down from the calling TCS. The thread that created the isolate is not usable
 */
int enclave_svm_isolate_destroy(uint64_t isolate) {
    graal_isolatethread_t* thread = NULL;
    int ret = graal_attach_thread((graal_isolate_t*)isolate, &thread);
    if (enable_trace_symbol_calling == 0x1) { printf("[tee_sdk] destroy: tcs=%p thread=%p attach=%d\n", (void*)pthread_self(), (void*)thread, ret); }
    if (ret != 0) { return ret; }
    return graal_detach_all_threads_and_tear_down_isolate(thread);
}

int enclave_svm_calling_entry(uint64_t isolate, void* input, size_t input_length, void* output, size_t* output_length, enclave_calling_stub stub) {
    enc_data_t request;
    enc_data_t response;

    request.data = (char*) input;
    request.data_len = input_length;
    response.data = NULL;
    response.data_len = 0x0;

    int ret = stub(isolate, &request, &response, &g_callbacks);
    if(ret != 0) { return ret; }

    *(int64_t*)output = (int64_t)response.data;
    *output_length = response.data_len;

    return 0x0;
}

int load_enclave_svm_services(uint64_t isolate, void* input, size_t input_length, void* output, size_t* output_length) {
    return enclave_svm_calling_entry(isolate, input, input_length, output, output_length, (enclave_calling_stub)java_loadservice_invoke);
}

int invoke_enclave_svm_service(uint64_t isolate, void* input, size_t input_length, void* output, size_t* output_length) {
    return enclave_svm_calling_entry(isolate, input, input_length, output, output_length, (enclave_calling_stub)java_enclave_invoke);
}

int unload_enclave_svm_service(uint64_t isolate, void* input, size_t input_length, void* output, size_t* output_length) {
    return enclave_svm_calling_entry(isolate, input, input_length, output, output_length, (enclave_calling_stub)java_unloadservice_invoke);
}

/*
 * Describes a thread running within an SGX enclave: thread routine, arguments and TCS handle
 */
typedef struct tee_sdk_thread {
    void* (*start_routine)(void*);
    void* arg;
    void* real;                   // libsgx_pthread handle, set by pthread_create
    volatile int done;            // SVM's start routine returned
    struct tee_sdk_thread* next;
} tee_sdk_thread_t;

static tee_sdk_thread_t* g_threads = NULL;
static sgx_spinlock_t g_threads_lock = SGX_SPINLOCK_INITIALIZER;

// template thread start routine: cleanup stale registered isolates on assigned TCS
static void* tee_sdk_thread_start(void* data) {
    tee_sdk_thread_t* t = (tee_sdk_thread_t*)data;

    // The TCS is ours until this thread ends, so a leftover IsolateThread on it is not in use.
    // Check whether GraalVM has an IsolateThread registered on this TCS
    graal_isolatethread_t* leftover = g_isolate == NULL ? NULL : graal_get_current_thread(g_isolate);
    if (enable_trace_symbol_calling == 0x1) { printf("[tee_sdk] thread start: tcs=%p leftover=%p\n", (void*)pthread_self(), (void*)leftover); }
    if (leftover != NULL) {
        graal_detach_thread(leftover);
    }
    void* ret = t->start_routine(t->arg);
    if (enable_trace_symbol_calling == 0x1) {
        printf("[tee_sdk] thread end: tcs=%p still attached=%p\n", (void*)pthread_self(),
               (void*)(g_isolate == NULL ? NULL : graal_get_current_thread(g_isolate)));
    }
    t->done = 1;
    return ret;
}

int __real_pthread_create(void* thread, const void* attr, void* (*start_routine)(void*), void* arg);
int __real_pthread_join(void* thread, void** retval);

/* pthread_create wrapper */
int __wrap_pthread_create(void* thread, const void* attr, void* (*start_routine)(void*), void* arg) {
    // create thread instance
    tee_sdk_thread_t* t = (tee_sdk_thread_t*)calloc(1, sizeof(tee_sdk_thread_t));
    if (t == NULL) {
        return EAGAIN;
    }
    t->start_routine = start_routine;
    t->arg = arg;
    // create real thread + assign TCS address (handle)
    int ret = __real_pthread_create(&t->real, attr, tee_sdk_thread_start, t);
    if (ret != 0) {
        free(t);
        return ret;
    }
    *(void**)thread = t->real;
    // record thread atomically
    sgx_spin_lock(&g_threads_lock);
    t->next = g_threads;
    g_threads = t;
    sgx_spin_unlock(&g_threads_lock);
    return 0;
}

/*
 * pthread_join wrapper. Target represents the thread's TCS address.
 * For this reason, we need to stop-the-world and look for the TCS currently handling the target.
 */
int __wrap_pthread_join(void* thread, void** retval) {
    // join every stopped thread (by pattern) + thread with current handle if provided
    tee_sdk_thread_t* reap = NULL;
    sgx_spin_lock(&g_threads_lock);
    for (tee_sdk_thread_t** p = &g_threads; *p != NULL;) {
        tee_sdk_thread_t* t = *p;
        // if finished / target thread record
        if (t->done || t->real == thread) {
            *p = t->next;
            t->next = reap;
            reap = t;
        } else {
            // otherwise skip
            p = &t->next;
        }
    }
    sgx_spin_unlock(&g_threads_lock);

    // join each instance
    while (reap != NULL) {
        tee_sdk_thread_t* t = reap;
        reap = t->next;
        // join every stopped thread + pass parameter to target
        __real_pthread_join(t->real, t->real == thread ? retval : NULL);
        free(t);
    }
    return 0;
}
