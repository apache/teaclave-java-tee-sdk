# Licensed to the Apache Software Foundation (ASF) under one
# or more contributor license agreements.  See the NOTICE file
# distributed with this work for additional information
# regarding copyright ownership.  The ASF licenses this file
# to you under the Apache License, Version 2.0 (the
# "License"); you may not use this file except in compliance
# with the License.  You may obtain a copy of the License at
#
#   http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing,
# software distributed under the License is distributed on an
# "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
# KIND, either express or implied.  See the License for the
# specific language governing permissions and limitations
# under the License.

include $(BUILD_SCRIPT_DIR)/../config/config.mk
include $(BUILD_SCRIPT_DIR)/../config/platform/tee_sdk_svm/jni/config.mk

XATTR_STUB_SRC := /opt/javaenclave/stubs/xattr_stubs.c
XATTR_STUB_OBJ := ${ENCLAVE_BASE_DIR}/target/enclave_workspace/xattr_stubs.o
LIBC_STUB_SRC := /opt/javaenclave/stubs/libc_stubs.c
LIBC_STUB_OBJ := ${ENCLAVE_BASE_DIR}/target/enclave_workspace/libc_stubs.o

LIB_SUNEC_FLAG :=

.PHONY: all build clean

all: build

build:
ifeq ($(TEE_SDK), TRUE)
    # remove lib_tee_sdk_svm_load.so from target/svm-output, because it's
    # compiled target to common execution environment.
	rm -rf ${ENCLAVE_BASE_DIR}/target/svm-output/lib_tee_sdk_svm_load.so

    # copy part of dependency underlying libs to enclave_workspace
	cp ${JAVA_HOME}/lib/svm/clibraries/linux-amd64/glibc/libjvm.a        ${ENCLAVE_BASE_DIR}/target/enclave_workspace
	cp ${JAVA_HOME}/lib/svm/clibraries/linux-amd64/glibc/liblibchelper.a ${ENCLAVE_BASE_DIR}/target/enclave_workspace

	# copy libenc_sunec.a from svm-output to enclave_workspace if it exist.
	cp ${ENCLAVE_BASE_DIR}/target/svm-output/libenc_sunec.a ${ENCLAVE_BASE_DIR}/target/enclave_workspace 2>/dev/null || :

	# compile xattr stubs
	$(CC) -c -fPIC -ffunction-sections -fdata-sections -fvisibility=hidden -o ${XATTR_STUB_OBJ} ${XATTR_STUB_SRC}
	# compile libc stubs
	$(CC) -c -fPIC -ffunction-sections -fdata-sections -fvisibility=hidden -o ${LIBC_STUB_OBJ} ${LIBC_STUB_SRC}

    ifneq ($(wildcard ${ENCLAVE_BASE_DIR}/target/enclave_workspace/libenc_sunec.a),)
		LIB_SUNEC_FLAG := -lenc_sunec
    else ifneq ($(wildcard ${JAVA_HOME}/lib/static/linux-amd64/glibc/libsunec.a),)
		LIB_SUNEC_FLAG := -lsunec
    endif

	# libsimdsort: the JDK's native Arrays.sort for primitive arrays (JDK 22+), which native-image links into
	# shared images itself but not into this relocatable object.
	# 64 KiB pages: native-image aligns its sections to 64 KiB, and sgx_sign rejects segments that overlap once
	# rounded up to their alignment, which happens with 4 KiB pages depending on where .rodata ends.
	$(CC) -o ${ENCLAVE_BASE_DIR}/target/svm-output/lib_tee_sdk_svm_load \
	/opt/javaenclave/bin/platform/tee_sdk_svm/*.o ${ENCLAVE_BASE_DIR}/target/svm-output/lib_tee_sdk_svm_load.o \
	${XATTR_STUB_OBJ} ${LIBC_STUB_OBJ} \
	-L${JAVA_HOME}/lib/static/linux-amd64/glibc    \
	-L${ENCLAVE_BASE_DIR}/target/enclave_workspace \
	-fpie -ljava -lzip -lnio -lnet $(LIB_SUNEC_FLAG) -ljvm -llibchelper -lsimdsort \
	$(TS_ENCLAVE_LDFLAGS) -Wl,--wrap=pthread_create -Wl,--wrap=pthread_join -Wl,-z,max-page-size=0x10000 -Wl,-z,common-page-size=0x10000 -Wl,--version-script=$(BUILD_SCRIPT_DIR)/../config/platform/tee_sdk_svm/edl/tee_sdk_enclave.lds

    # create tee_sdk.conf
	/bin/bash ${BUILD_SCRIPT_DIR}/create_tee_sdk_configure.sh ${ENCLAVE_BASE_DIR}/src/main/resources ${ENCLAVE_BASE_DIR}/target/enclave_workspace

    ifeq ($(ENCLAVE_PRIVATE_PEM_PATH), )
		openssl genrsa -out ${ENCLAVE_BASE_DIR}/target/enclave_workspace/private.pem -3 3072
		$(SGX_ENCLAVE_SIGNER) sign -enclave ${ENCLAVE_BASE_DIR}/target/svm-output/lib_tee_sdk_svm_load \
		-out ${ENCLAVE_BASE_DIR}/target/svm-output/lib_tee_sdk_svm_load.signed \
		-config ${ENCLAVE_BASE_DIR}/target/enclave_workspace/TeeSDK.conf -key ${ENCLAVE_BASE_DIR}/target/enclave_workspace/private.pem
    else
		$(SGX_ENCLAVE_SIGNER) sign -enclave ${ENCLAVE_BASE_DIR}/target/svm-output/lib_tee_sdk_svm_load \
        -out ${ENCLAVE_BASE_DIR}/target/svm-output/lib_tee_sdk_svm_load.signed \
        -config ${ENCLAVE_BASE_DIR}/target/enclave_workspace/TeeSDK.conf -key $(ENCLAVE_PRIVATE_PEM_PATH)
    endif
endif

ifeq ($(EMBEDDED_LIB_OS), TRUE)
	/bin/bash ${BUILD_SCRIPT_DIR}/libos_occlum_enclave_build.sh
endif
