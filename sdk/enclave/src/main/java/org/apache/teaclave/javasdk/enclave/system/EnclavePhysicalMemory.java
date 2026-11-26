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

package org.apache.teaclave.javasdk.enclave.system;

import org.apache.teaclave.javasdk.enclave.c.EnclaveEnvironment;
import com.oracle.svm.core.heap.PlatformPhysicalMemorySupport;
import com.oracle.svm.shared.util.VMError;
import org.graalvm.word.UnsignedWord;
import org.graalvm.word.WordFactory;


/**
 * Physical memory implementation for Enclave environment. The sysconf(_SC_PAGESIZE()) and
 * sysconf(_SC_PHYS_PAGES()) might be invalid in SGX based SDK environment, so we read them from
 * custom native methods
 */
public class EnclavePhysicalMemory extends PlatformPhysicalMemorySupport {
    @Override
    public UnsignedWord size() {
        long numberOfPhysicalMemoryPages = EnclaveEnvironment.getPhysicalPageNumber();
        if (numberOfPhysicalMemoryPages < 0) {
            throw VMError.shouldNotReachHere("Physical memory size (number of pages) not available");
        }
        long sizeOfAPhysicalMemoryPage = EnclaveEnvironment.getPhysicalPageSize();
        if (sizeOfAPhysicalMemoryPage < 0) {
            throw VMError.shouldNotReachHere("Physical memory size ( page size ) not available");
        }
        return WordFactory.unsigned(numberOfPhysicalMemoryPages).multiply(WordFactory.unsigned(sizeOfAPhysicalMemoryPage));
    }
}
