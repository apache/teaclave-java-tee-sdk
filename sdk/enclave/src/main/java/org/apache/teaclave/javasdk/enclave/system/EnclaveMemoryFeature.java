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

import org.apache.teaclave.javasdk.enclave.EnclaveOptions;
import org.apache.teaclave.javasdk.enclave.c.EnclaveEnvironment;
import com.oracle.svm.core.heap.PlatformPhysicalMemorySupport;
import com.oracle.svm.core.os.CopyingImageHeapProvider;
import com.oracle.svm.core.os.ImageHeapProvider;
import com.oracle.svm.core.os.VirtualMemoryProvider;
import org.graalvm.nativeimage.ImageSingletons;
import org.graalvm.nativeimage.hosted.Feature;
import org.graalvm.nativeimage.impl.RuntimeClassInitializationSupport;

/**
 * Native image queries the memory page size and heap pages number at runtime with {@code sysconf(_SC_PHYS_PAGES)} and
 * {@code sysconf(_SC_PAGESIZE)}, just as POSIX defined. However, such operations are not supported by some enclave SDKs,
 * such as OE and TEE.
 * We define three custom native methods to get the corresponding memory information: {@link EnclaveEnvironment#getPhysicalPageNumber()},
 * {@link EnclaveEnvironment#getPhysicalPageSize()} and {@link EnclaveEnvironment#getVirtualPageSize()}. They should be
 * implemented in native code and linked by out framework. See {@code test/resources/native/enc_invoke_entry_test.c} and
 * {@code org.apache.teaclave.javasdk.enclave.NativeImageTest#compileJNILibrary()} for details.
 * <p>
 * The image heap is copied into enclave memory instead of being mapped from the image file: the Linux provider would open
 * the file through the host and then fail to map it ({@code MAP_HEAP_FAILED}).
 * <p>
 * The Linux defaults are only installed (in {@code duringSetup} / {@code beforeAnalysis}) when no singleton is present
 * yet, so registering ours here is enough. Registered through {@code --features} in this jar's {@code native-image.properties}.
 */
public class EnclaveMemoryFeature implements Feature {

    @Override
    public void afterRegistration(AfterRegistrationAccess access) {
        if (EnclaveOptions.RunInEnclave.getValue()) {
            RuntimeClassInitializationSupport rci = ImageSingletons.lookup(RuntimeClassInitializationSupport.class);
            rci.initializeAtBuildTime("org.apache.teaclave.javasdk.enclave.system.EnclaveVirtualMemoryProvider", "Native Image classes are always initialized at build time");
            rci.initializeAtBuildTime("org.apache.teaclave.javasdk.enclave.system.EnclavePhysicalMemory", "Stored in ImageSingletons as PlatformPhysicalMemorySupport.");
            ImageSingletons.add(PlatformPhysicalMemorySupport.class, new EnclavePhysicalMemory());
            ImageSingletons.add(VirtualMemoryProvider.class, new EnclaveVirtualMemoryProvider());
            ImageSingletons.add(ImageHeapProvider.class, new CopyingImageHeapProvider());
        }
    }
}
