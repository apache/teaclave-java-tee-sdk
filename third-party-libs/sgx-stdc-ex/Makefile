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


# Intel "stdc_ex" POSIX layer (libsgx_tstdc_ex.a / libsgx_ustdc_ex.a + sgx_stdc_ex.edl + extra tlibc
# headers), rebuilt against a stock Intel SGX SDK. Upstream only ever shipped it in the linux-sgx tag
# stdc_ex_1.0 (= sgx_2.17.1 + 1 commit); newer SDKs dropped it, but the TEE_SDK enclave depends on it.
#
# Sources (LICENSE lists each file's license): tlibc_ex/, ulibc_ex/, sgx_stdc_ex.edl and include/ come
# from stdc_ex_1.0 unmodified, except include/stdlib.h, merged with SDK 2.30's version (posix_memalign,
# aligned_alloc); internal/ comes from confidential-computing.sgx.sdk tag sgx_2.30.
#
#   make && sudo make install SGX_SDK=/opt/teesdk/sgxsdk

SGX_SDK ?= /opt/teesdk/sgxsdk
EDGER8R := $(SGX_SDK)/bin/x64/sgx_edger8r
BUILD   := build

COMMON_FLAGS := -m64 -O2 -ffunction-sections -fdata-sections -fstack-protector-strong -fcf-protection \
                -I. -Iinternal -I$(BUILD)
# Trusted side: same freestanding flags as the SDK's own enclave libraries (compiled as C++ upstream).
T_FLAGS := $(COMMON_FLAGS) -ffreestanding -nostdinc -nostdinc++ -fvisibility=hidden -fpie -U__STRICT_ANSI__ \
           -Iinclude -I$(SGX_SDK)/include -I$(SGX_SDK)/include/tlibc -I$(SGX_SDK)/include/libcxx
U_FLAGS := $(COMMON_FLAGS) -fPIC -I$(SGX_SDK)/include

T_OBJ := $(patsubst %.c,$(BUILD)/%.o,$(wildcard tlibc_ex/*.c)) $(BUILD)/internal/se_trace.o
U_OBJ := $(patsubst %.c,$(BUILD)/%.o,$(wildcard ulibc_ex/*.c))

.PHONY: all install clean
all: $(BUILD)/libsgx_tstdc_ex.a $(BUILD)/libsgx_ustdc_ex.a

$(BUILD)/sgx_stdc_ex_t.h: sgx_stdc_ex.edl
	@mkdir -p $(BUILD)
	$(EDGER8R) --header-only --trusted $< --search-path $(SGX_SDK)/include --trusted-dir $(BUILD)

$(BUILD)/sgx_stdc_ex_u.h: sgx_stdc_ex.edl
	@mkdir -p $(BUILD)
	$(EDGER8R) --header-only --untrusted $< --search-path $(SGX_SDK)/include --untrusted-dir $(BUILD)

$(BUILD)/tlibc_ex/%.o: tlibc_ex/%.c $(BUILD)/sgx_stdc_ex_t.h
	@mkdir -p $(@D)
	$(CXX) $(T_FLAGS) -c $< -o $@

$(BUILD)/internal/%.o: internal/%.c $(BUILD)/sgx_stdc_ex_t.h
	@mkdir -p $(@D)
	$(CXX) $(T_FLAGS) -c $< -o $@

$(BUILD)/ulibc_ex/%.o: ulibc_ex/%.c $(BUILD)/sgx_stdc_ex_u.h
	@mkdir -p $(@D)
	$(CC) $(U_FLAGS) -c $< -o $@

$(BUILD)/libsgx_tstdc_ex.a: $(T_OBJ)
	$(AR) rcsD $@ $^

$(BUILD)/libsgx_ustdc_ex.a: $(U_OBJ)
	$(AR) rcsD $@ $^

install: all
	cp $(BUILD)/libsgx_tstdc_ex.a $(BUILD)/libsgx_ustdc_ex.a $(SGX_SDK)/lib64/
	cp sgx_stdc_ex.edl $(SGX_SDK)/include/
	cp -R include/. $(SGX_SDK)/include/tlibc/
	# stdc_ex_1.0 made the SDK's pthread_self weak (sdk/pthread/pthread.cpp) so the TEE SDK can override it.
	objcopy --weaken-symbol=pthread_self $(SGX_SDK)/lib64/libsgx_pthread.a

clean:
	rm -rf $(BUILD)
