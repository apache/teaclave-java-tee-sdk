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

# Build entry point for Ubuntu 26.04 / SGX SDK 2.30 (tools/cicd/ubuntu-26.04/Dockerfile).
# The Ubuntu 18.04 / Anolis CI scripts still go through build.sh.

MVN         ?= mvn
MAVEN_FLAGS ?= -DskipTests
SDK_PROFILE ?=
PREFIX      ?= /opt/javaenclave
SGX_SDK     ?= /opt/teesdk/sgxsdk
GRAALVM_HOME ?= $(JAVA_HOME)
SGX_MODE    ?= HW

export JAVA_HOME := $(GRAALVM_HOME)
export GRAALVM_HOME
# The builder jars and graal-processor come from this installation, so its version drives the build.
GRAALVM_VERSION := $(shell sed -n 's/^GRAALVM_VERSION="\(.*\)"/\1/p' $(GRAALVM_HOME)/release)
override MAVEN_FLAGS += -Dgraalvm.version=$(GRAALVM_VERSION)
# Read by sdk/native/config/platform/tee_sdk_svm/jni/config.mk (SDK and app enclave builds).
export SGX_MODE
# The *_sim runtime libraries ship only with the SGX SDK, not with the system packages.
ifneq ($(SGX_MODE),HW)
export LD_LIBRARY_PATH := $(SGX_SDK)/lib64$(if $(LD_LIBRARY_PATH),:$(LD_LIBRARY_PATH))
endif

.PHONY: all help deps sdk install test clean

all: sdk

help:
	@echo "Make targets:"
	@echo "  make deps     - Install sgx-stdc-ex into the SGX SDK and graal-processor into ~/.m2; generate graal_isolate.h."
	@echo "  make [sdk]    - deps + build and install BouncyCastle native and the SDK into ~/.m2."
	@echo "  make install  - sdk + copy bin/config/stubs/build_app to PREFIX."
	@echo "  make test     - Build and run the test suite (test/Makefile)."
	@echo "  make clean    - Remove build artifacts."
	@echo ""
	@echo "Variables:"
	@echo "  MVN=<path>              Maven binary (default: mvn)"
	@echo "  MAVEN_FLAGS='<flags>'   Extra Maven flags (default: $(MAVEN_FLAGS))"
	@echo "  SDK_PROFILE=-Pnative    Also native-compile sdk/enclave (slow, sanity check only)"
	@echo "  PREFIX=<dir>            Install dir (default: $(PREFIX))"
	@echo "  SGX_SDK=<dir>           SGX SDK dir (default: $(SGX_SDK))"
	@echo "  SGX_MODE=SIM            Build and run TEE_SDK enclaves in simulation (default: HW)."
	@echo "                          Rebuild everything (sdk and test) when switching modes."

# Intel dropped the stdc_ex POSIX layer after SGX SDK 2.17; the SDK links against this rebuild.
# GraalVM no longer ships graal_isolate.h; native-image emits it next to every shared image, so an empty
# one yields the header for the SDK's native wrappers, always matching the installed GraalVM.
deps:
	$(MAKE) -C third-party-libs/sgx-stdc-ex install clean SGX_SDK=$(SGX_SDK)
	$(MVN) -q install:install-file -DgroupId=org.graalvm.compiler -DartifactId=graal-processor \
		-Dversion=$(GRAALVM_VERSION) -Dpackaging=jar -Dfile=$(GRAALVM_HOME)/lib/graal/graal-processor.jar
	tmp=$$(mktemp -d) && $(GRAALVM_HOME)/bin/native-image --shared -Ob -cp $$tmp -o $$tmp/graal_isolate \
		&& cp $$tmp/graal_isolate.h sdk/native/include/; rc=$$?; rm -rf $$tmp; exit $$rc

sdk: deps
	$(MVN) -f third-party-libs/bouncycastle-native/pom.xml $(MAVEN_FLAGS) clean install
	$(MVN) -f sdk/pom.xml $(MAVEN_FLAGS) $(SDK_PROFILE) clean install

install: sdk
	mkdir -p $(PREFIX)
	cp -r sdk/native/bin sdk/native/config sdk/native/stubs sdk/native/script/build_app $(PREFIX)/

test:
	$(MAKE) -C test build test

clean:
	$(MVN) -q -f sdk/pom.xml clean
	$(MVN) -q -f third-party-libs/bouncycastle-native/pom.xml clean
	$(MAKE) -C test clean
	$(MAKE) -C third-party-libs/sgx-stdc-ex clean
	rm -f sdk/native/include/graal_isolate.h
