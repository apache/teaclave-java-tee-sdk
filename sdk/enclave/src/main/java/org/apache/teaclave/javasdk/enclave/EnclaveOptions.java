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

package org.apache.teaclave.javasdk.enclave;

import com.oracle.svm.core.SubstrateOptions;
import com.oracle.svm.shared.option.HostedOptionKey;
import jdk.graal.compiler.options.Option;
import jdk.graal.compiler.options.OptionKey;
import jdk.graal.compiler.options.OptionStability;
import jdk.graal.compiler.options.OptionType;
import org.graalvm.collections.EconomicMap;

public class EnclaveOptions {
    @Option(help = "Use native function instead of accessing /dev/random /dev/urandom for getting random number.", type = OptionType.User, stability = OptionStability.STABLE)
//
    public static final HostedOptionKey<Boolean> UseNativeGetRandom = new HostedOptionKey<>(true);

    @Option(help = "Enable enclave features.", type = OptionType.User, stability = OptionStability.STABLE)
//
    public static final HostedOptionKey<Boolean> RunInEnclave = new HostedOptionKey<>(false) {
        @Override
        protected void onValueUpdate(EconomicMap<OptionKey<?>, Object> values, Boolean oldValue, Boolean newValue) {
            if (newValue) {
                SubstrateOptions.AllowVMInternalThreads.update(values, false);
                // There is no cgroup filesystem inside an enclave; physical memory comes from EnclavePhysicalMemory.
                SubstrateOptions.UseContainerSupport.update(values, false);
            }
        }
    };
}
