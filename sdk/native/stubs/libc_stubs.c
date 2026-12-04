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

// libc symbols referenced by the GraalVM 25 runtime and JDK static libraries that neither the
// SGX trusted libc nor tee_sdk_symbol.o provide. None of them has a meaningful enclave equivalent,
// so they either forward to an existing enclave function or fail cleanly.

#include <errno.h>
#include <pthread.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <time.h>
#include <sys/mman.h>
#include <sys/resource.h>
#include <sys/stat.h>

// Replaces liblibchelper's getThreadId, syscall(SYS_gettid): the trusted libc has no gettid.
// (low 31 bits of an in-enclave address, unique while the enclave spans less than 2 GiB)
int getThreadId(void) {
    int id = (int) ((uintptr_t) pthread_self() & 0x7fffffff);
    return id != 0 ? id : 1;
}

struct dl_info_stub;
int dladdr(const void *addr, struct dl_info_stub *info) { return 0; }
int dlclose(void *handle) { return 0; }

int pthread_condattr_destroy(pthread_condattr_t *attr) { return 0; }

// the enclave has no locale data, so everything is "C".
char *setlocale(int category, const char *locale) { return "C"; }

FILE *fopen64(const char *path, const char *mode) { return fopen(path, mode); }
int getrlimit64(int resource, struct rlimit *rlim) { return getrlimit(resource, rlim); }

int fchmodat(int dirfd, const char *path, mode_t mode, int flags) { errno = ENOSYS; return -1; }
int futimens(int fd, const struct timespec times[2]) { errno = ENOSYS; return -1; }
int utimensat(int dirfd, const char *path, const struct timespec times[2], int flags) { errno = ENOSYS; return -1; }

void *mremap(void *old_address, size_t old_size, size_t new_size, int flags, ...) { errno = ENOMEM; return MAP_FAILED; }

struct tm *localtime_r(const time_t *timep, struct tm *result) {
    struct tm *t = localtime(timep);
    if (t == NULL) {
        return NULL;
    }
    *result = *t;
    return result;
}

// UTC breakdown (Howard Hinnant's civil_from_days); the trusted libc has no gmtime.
struct tm *gmtime_r(const time_t *timep, struct tm *result) {
    long long t = *timep;
    long long days = t / 86400, secs = t % 86400;
    if (secs < 0) {
        secs += 86400;
        days--;
    }
    memset(result, 0, sizeof(*result));
    result->tm_hour = (int) (secs / 3600);
    result->tm_min = (int) (secs % 3600 / 60);
    result->tm_sec = (int) (secs % 60);
    result->tm_wday = (int) ((days % 7 + 11) % 7); // 1970-01-01 was a Thursday
    long long z = days + 719468;
    long long era = (z >= 0 ? z : z - 146096) / 146097;
    long long doe = z - era * 146097;
    long long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
    long long doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    long long mp = (5 * doy + 2) / 153;
    long long month = mp < 10 ? mp + 3 : mp - 9;
    long long year = yoe + era * 400 + (month <= 2);
    result->tm_mday = (int) (doy - (153 * mp + 2) / 5 + 1);
    result->tm_mon = (int) (month - 1);
    result->tm_year = (int) (year - 1900);
    int leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0;
    static const int cumdays[] = {0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334};
    result->tm_yday = cumdays[month - 1] + (int) (doy - (153 * mp + 2) / 5) + (leap && month > 2);
    return result;
}
