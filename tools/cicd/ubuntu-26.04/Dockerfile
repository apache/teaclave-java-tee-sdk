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


# Teaclave Java TEE SDK on Ubuntu 26.04 + Intel SGX SDK 2.30 / DCAP 1.27 (MOCK_IN_SVM + TEE_SDK).
# EMBEDDED_LIB_OS (Occlum) is not supported: Occlum has no packages for this release.
#
#   docker build --platform linux/amd64 -f tools/cicd/ubuntu-26.04/Dockerfile -t teaclave-java-tee-sdk:ubuntu26.04 .

FROM ubuntu:26.04 AS base

SHELL ["/bin/bash", "-o", "pipefail", "-c"]

ARG SGX_SDK_VERSION=2.30.101.1
ARG SGX_REPO=https://download.01.org/intel-sgx
# GraalVM CE innovation release (JDK 25). Asset names: github.com/graalvm/graalvm-ce-builds/releases
ARG GRAALVM_TAG=graal-25.6.5.1
ARG GRAALVM_ASSET=graalvm-community-jdk-25i6-25.0.5.1_linux-x64_bin.tar.gz

ENV DEBIAN_FRONTEND=noninteractive \
    GRAALVM_HOME=/root/tools/graalvm \
    JAVA_HOME=/root/tools/graalvm \
    PATH=/root/tools/graalvm/bin:${PATH}

RUN apt-get update \
  && apt-get install -y --no-install-recommends \
    build-essential ca-certificates curl git jq libarchive-tools maven openssl python3 zlib1g-dev \
  && curl -fsSL "${SGX_REPO}/sgx_repo/ubuntu/intel-sgx-deb.key" -o /usr/share/keyrings/intel-sgx.asc \
  && echo "deb [arch=amd64 signed-by=/usr/share/keyrings/intel-sgx.asc] ${SGX_REPO}/sgx_repo/ubuntu resolute main" \
    > /etc/apt/sources.list.d/intel-sgx.list \
  && apt-get update \
  && apt-get install -y --no-install-recommends \
    libsgx-urts libsgx-quote-ex-dev \
    libsgx-dcap-ql-dev libsgx-dcap-quote-verify-dev libsgx-dcap-default-qpl \
  && rm -rf /var/lib/apt/lists/*

# GNU tar 1.35 (26.04) fails to create nested dirs under Rosetta/QEMU x86 emulation ("Cannot mkdir:
# Function not implemented"); bsdtar works everywhere, so it is used for all archive extraction.

# Intel SGX SDK (paths below are hard-coded by the SDK build: /opt/teesdk/sgxsdk).
RUN curl -fsSL -o /tmp/sgx_sdk.bin \
    "${SGX_REPO}/latest/linux-latest/distro/ubuntu26.04-server/sgx_linux_x64_sdk_${SGX_SDK_VERSION}.bin" \
  && sed -i '0,/^tar zxf/s//bsdtar zxf/' /tmp/sgx_sdk.bin \
  && chmod +x /tmp/sgx_sdk.bin \
  && /tmp/sgx_sdk.bin --prefix /opt/teesdk \
  && rm /tmp/sgx_sdk.bin

# GraalVM CE (JDK 25); native-image is bundled since 23.0, so there is no `gu install` step.
RUN mkdir -p /root/tools/graalvm \
  && curl -fsSL "https://github.com/graalvm/graalvm-ce-builds/releases/download/${GRAALVM_TAG}/${GRAALVM_ASSET}" \
    | bsdtar -xzf - -C /root/tools/graalvm --strip-components 1 \
  && native-image --version

# --- Build the SDK and install it to /opt/javaenclave ---------------------------------------
FROM base AS sdk

COPY . /tmp/teaclave-sdk
WORKDIR /tmp/teaclave-sdk
RUN make install && rm -rf /tmp/teaclave-sdk
WORKDIR /
