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

package org.apache.teaclave.javasdk.tool.optimize;

import jdk.vm.ci.hotspot.HotSpotJVMCIRuntime;
import jdk.vm.ci.meta.MetaAccessProvider;
import jdk.vm.ci.meta.ResolvedJavaMethod;
import jdk.vm.ci.meta.ResolvedJavaType;
import org.apache.teaclave.javasdk.common.annotations.EnclaveService;
import org.graalvm.collections.EconomicMap;
import jdk.graal.compiler.core.common.CompilationIdentifier;
import jdk.graal.compiler.debug.DebugContext;
import jdk.graal.compiler.graph.NodeSourcePosition;
import jdk.graal.compiler.hotspot.HotSpotGraalCompiler;
import jdk.graal.compiler.hotspot.HotSpotGraphBuilderInstance;
import jdk.graal.compiler.java.GraphBuilderPhase;
import jdk.graal.compiler.nodes.InvokeWithExceptionNode;
import jdk.graal.compiler.nodes.StructuredGraph;
import jdk.graal.compiler.nodes.cfg.HIRBlock;
import jdk.graal.compiler.nodes.cfg.ControlFlowGraph;
import jdk.graal.compiler.nodes.graphbuilderconf.GraphBuilderConfiguration;
import jdk.graal.compiler.nodes.graphbuilderconf.InvocationPlugins;
import jdk.graal.compiler.options.OptionKey;
import jdk.graal.compiler.options.OptionValues;
import jdk.graal.compiler.phases.OptimisticOptimizations;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static jdk.graal.compiler.debug.DebugOptions.Dump;

public class ECallInLoopDetector {

    private static HotSpotGraalCompiler compiler;
    private static MetaAccessProvider accessProvider;
    private static final boolean DEBUG;
    private static OptionValues options;

    static {
        DEBUG = Boolean.parseBoolean(System.getProperty("optimization.debug", "false"));
        HotSpotJVMCIRuntime jvmciRuntime = HotSpotJVMCIRuntime.runtime();
        compiler = (HotSpotGraalCompiler) jvmciRuntime.getCompiler();
        accessProvider = jvmciRuntime.getHostJVMCIBackend().getMetaAccess();
        options = compiler.getGraalRuntime().getOptions();
        if (DEBUG) {
            Dump.update((EconomicMap<OptionKey<?>, Object>) options.getMap(), ":3");
        }
    }

    /**
     * Check if there is Ecall inside loop in the given method. See the test case {@code ECallInLoopDetectorTest} for
     * example illustration.
     *
     * @param m method to check
     * @return a list of inside-loop-Ecall positions in the method, empty if none.
     */
    public static List<NodeSourcePosition> check(Method m) {
        StructuredGraph graph = getGraph(m);
        List<NodeSourcePosition> ret = new ArrayList<>();
        ControlFlowGraph cfg = ControlFlowGraph.computeForSchedule(graph);
        graph.getNodes(InvokeWithExceptionNode.TYPE).forEach(n -> {
            HIRBlock block = cfg.blockFor(n);
            if (block != null && block.getLoop() != null) {
                ResolvedJavaMethod method = n.getTargetMethod();
                if (isEnclaveService(method.getDeclaringClass())) {
                    ret.add(n.getNodeSourcePosition());
                }
            }
        });
        if (!ret.isEmpty()) {
            int len = ret.size();
            System.out.println("Detected " + len + " enclave service calls inside loop.");
            for (int i = 0; i < len; i++) {
                System.out.println((i + 1) + ". " + ret.get(i));
            }
        }
        return ret;
    }

    private static StructuredGraph getGraph(Method method) {
        ResolvedJavaMethod javaMethod = accessProvider.lookupJavaMethod(method);
        DebugContext debug = new DebugContext.Builder(options, compiler.getDebugHandlersFactories()).build();

        StructuredGraph graph = compiler.createGraph(javaMethod, -1, null,
                CompilationIdentifier.INVALID_COMPILATION_ID, options, debug);
        try (DebugContext.Scope s = debug.scope("detectECallInLoop", graph)) {
            InvocationPlugins plugins = new InvocationPlugins();
            GraphBuilderConfiguration graphBuilderConfig = GraphBuilderConfiguration.getDefault(new GraphBuilderConfiguration.Plugins(plugins))
                    .withNodeSourcePosition(true)
                    .withEagerResolving(true)
                    .withRetainLocalVariables(true);

            GraphBuilderPhase.Instance graphBuilder = new HotSpotGraphBuilderInstance(compiler.getGraalRuntime().getHostProviders(), graphBuilderConfig, OptimisticOptimizations.NONE, null);
            graphBuilder.apply(graph);
            if (DEBUG) {
                debug.dump(3, graph, "");
            }
        } catch (Throwable throwable) {
            throwable.printStackTrace();
        }
        return graph;
    }

    /**
     * Scan the entire class hierarchy tree to find if it implements any interface
     * annotated with @EnclaveService
     */
    private static Class<?> loadedClass(ResolvedJavaType type) {
        try {
            return Class.forName(type.toJavaName(), false, ECallInLoopDetector.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Can't load " + type.toJavaName(), e);
        }
    }

    private static boolean isEnclaveService(ResolvedJavaType type) {
        Deque<ResolvedJavaType> workList = new ArrayDeque<>();
        workList.push(type);
        while (!workList.isEmpty()) {
            ResolvedJavaType top = workList.pop();
            // JVMCI types no longer expose java.lang.reflect annotations; go through the loaded Class.
            if (loadedClass(top).isAnnotationPresent(EnclaveService.class)) {
                return true;
            } else {
                for (ResolvedJavaType anInterface : top.getInterfaces()) {
                    workList.push(anInterface);
                }
            }
        }
        return false;
    }
}
