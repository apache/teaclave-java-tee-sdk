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

package org.apache.teaclave.javasdk.test.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Iterator;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.apache.teaclave.javasdk.host.Enclave;
import org.apache.teaclave.javasdk.host.EnclaveFactory;
import org.apache.teaclave.javasdk.host.EnclaveType;
import org.apache.teaclave.javasdk.test.common.ConcurrencyCalculate;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@Timeout(
    value = 30,
    unit = TimeUnit.SECONDS,
    threadMode = Timeout.ThreadMode.SEPARATE_THREAD
)
public class TestEnclaveConcurrency {

    private Enclave currentEnclave;
    protected ConcurrencyCalculate concurrencyService;

    void setUp(EnclaveType type) throws Exception {
        System.out.println("[host] Creating enclave of type " + type + "...");
        currentEnclave = EnclaveFactory.create(type);

        Iterator<ConcurrencyCalculate> calcIter = currentEnclave.load(
            ConcurrencyCalculate.class
        );
        if (!calcIter.hasNext()) throw new RuntimeException(
            "No ConcurrencyCalculate found"
        );
        concurrencyService = calcIter.next();
    }

    void tearDown() throws Exception {
        if (currentEnclave != null) {
            System.out.println("[host] Destroying enclave...");
            currentEnclave.destroy();
            currentEnclave = null;
        }
    }

    @ParameterizedTest
    @EnumSource(
        value = EnclaveType.class,
        mode = EnumSource.Mode.EXCLUDE,
        names = { "NONE", "EMBEDDED_LIB_OS" }
    )
    void testEnclaveConcurrency(EnclaveType type) throws Exception {
        setUp(type);
        try {
            System.out.println("[host] Starting testEnclaveConcurrency");
            int concurrency = 10;
            int workload = 10_000;
            CountDownLatch latch0 = new CountDownLatch(1);
            CountDownLatch latch1 = new CountDownLatch(concurrency);

            for (int i = 0; i < concurrency; i++) {
                new Thread(() -> {
                    try {
                        latch0.await();
                        for (int i1 = 0; i1 < workload; i1++) {
                            concurrencyService.add(1);
                        }
                        latch1.countDown();
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                })
                    .start();
            }
            latch0.countDown();
            assertTrue(latch1.await(60, TimeUnit.SECONDS));
            assertEquals(concurrency * workload, concurrencyService.sum());
        } finally {
            tearDown();
        }
    }

    @ParameterizedTest
    @EnumSource(
        value = EnclaveType.class,
        mode = EnumSource.Mode.EXCLUDE,
        names = { "NONE", "EMBEDDED_LIB_OS" }
    )
    void testEnclaveConcurrencySync(EnclaveType type) throws Exception {
        setUp(type);
        try {
            System.out.println("[host] Starting testEnclaveConcurrencySync");
            int concurrency = 10;
            int workload = 20_000;
            CountDownLatch latch0 = new CountDownLatch(1);
            CountDownLatch latch1 = new CountDownLatch(concurrency);

            for (int i = 0; i < concurrency; i++) {
                new Thread(() -> {
                    try {
                        latch0.await();
                        concurrencyService.addSync(workload);
                        latch1.countDown();
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                })
                    .start();
            }
            latch0.countDown();
            assertTrue(latch1.await(60, TimeUnit.SECONDS));
            assertEquals(concurrency * workload, concurrencyService.sumSync());
        } finally {
            tearDown();
        }
    }
}
