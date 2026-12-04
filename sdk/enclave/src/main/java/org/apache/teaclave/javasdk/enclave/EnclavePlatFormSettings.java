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

import com.oracle.svm.guest.staging.feature.FeatureHandlerBase;
import com.oracle.svm.hosted.FeatureHandler;
import com.oracle.svm.shared.util.VMError;
import org.graalvm.nativeimage.hosted.Feature;

import java.lang.reflect.Field;
import java.util.List;

public class EnclavePlatFormSettings {
    private static final DummyFeature DUMMY_FEATURE = new DummyFeature();

    static class DummyFeature implements Feature {
    }

    public static void disableFeatures(FeatureHandler featureHandler, String... featureNames) {
        for (String featureName : featureNames) {
            replaceFeature(featureHandler, featureName, DUMMY_FEATURE);
        }
    }

    /**
     * Swap a registered feature instance for another one. Must run in {@code afterRegistration}, before any later
     * callback of the replaced feature fires; the replacement does not receive {@code afterRegistration} itself.
     */
    @SuppressWarnings("unchecked")
    public static void replaceFeature(FeatureHandler featureHandler, String featureName, Feature replacement) {
        try {
            Field featureInstancesField = FeatureHandlerBase.class.getDeclaredField("featureInstances");
            featureInstancesField.setAccessible(true);
            List<Feature> allFeatures = (List<Feature>) featureInstancesField.get(featureHandler);
            for (int i = 0; i < allFeatures.size(); i++) {
                if (allFeatures.get(i).getClass().getName().equals(featureName)) {
                    allFeatures.set(i, replacement);
                }
            }
        } catch (ReflectiveOperationException e) {
            throw VMError.shouldNotReachHere("Can't replace feature " + featureName, e);
        }
    }
}
