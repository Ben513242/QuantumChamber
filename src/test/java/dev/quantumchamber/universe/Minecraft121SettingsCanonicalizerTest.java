package dev.quantumchamber.universe;

import static dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.ROOT;
import static dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.attributeNode;
import static dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.blockNode;
import static dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.blockTagNode;
import static dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.canonicalNodes;
import static dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.effectNode;
import static dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.itemNode;
import static dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.singleItemTemplate;
import static dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.withItemLeafRegistries;
import static dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.itemLeafRegistriesWithout;
import static dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.itemLeafRegistriesWithForeign;
import static org.junit.jupiter.api.Assertions.*;
import dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.CanonicalEdge;
import dev.quantumchamber.universe.Minecraft121RegistryLeafTestFixtures.CanonicalGraph;
import java.util.Arrays;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;

class Minecraft121SettingsCanonicalizerTest {
    private static Minecraft121SettingsGraph.Key key(Minecraft121SettingsGraph.Kind kind, String id) {
        return new Minecraft121SettingsGraph.Key(kind, "minecraft:settings", "minecraft:" + id);
    }
    private static Minecraft121SettingsGraph graph() {
        var graph = new Minecraft121SettingsGraph();
        graph.payload(ROOT, NbtInt.of(1));
        return graph;
    }
    private static void rejects(String code, org.junit.jupiter.api.function.Executable action) {
        assertEquals(code, assertThrows(Minecraft121SettingsGraph.Failure.class, action).getMessage());
    }
    private static Minecraft121SettingsGraph limited(long nodes, long edges, long states,
            long resources, long raw, long totalRaw, long canonical, int depth) {
        return new Minecraft121SettingsGraph(new Minecraft121SettingsGraph.Limits(
                nodes, edges, states, resources, raw, totalRaw, canonical, depth));
    }
    @Test void requiredTargetMustHavePayloadAndCompletedOccurrence() {
        var g = graph();
        g.reference(ROOT, "required", key(Minecraft121SettingsGraph.Kind.REGISTRY,"target"), "root", "required");
        rejects("GRAPH_UNCLOSED", g::finish);
    }
    @Test void aliasOccurrenceCannotBeSkippedAfterSharedPayload() {
        var g = graph(); var target=key(Minecraft121SettingsGraph.Kind.REGISTRY,"target");
        var first=g.reference(ROOT,"first",target,"alias-a","required");
        g.payload(target,NbtInt.of(2)); g.expanded(first);
        g.reference(ROOT,"second",target,"alias-b","required");
        rejects("GRAPH_UNCLOSED",g::finish);
    }
    @Test void sameIdDifferentKindsAndUseRemainDistinct() {
        var g=graph(); var registry=key(Minecraft121SettingsGraph.Kind.REGISTRY,"same");
        var template=key(Minecraft121SettingsGraph.Kind.TEMPLATE,"same");
        var a=g.reference(ROOT,"a",registry,"root","required");
        var b=g.reference(ROOT,"b",template,"root","single");
        g.payload(registry,NbtInt.of(2)); g.expanded(a);
        rejects("GRAPH_UNCLOSED",g::finish);
    }
    @Test void completedCycleKeepsEdgesWithoutDuplicatingNodes() {
        var g=graph(); var child=key(Minecraft121SettingsGraph.Kind.REGISTRY,"child");
        var a=g.reference(ROOT,"child",child,"root","required"); g.payload(child,NbtInt.of(2));
        var b=g.reference(child,"back",ROOT,"root","required"); g.expanded(a); g.expanded(b);
        assertTrue(g.finish().length>0);
    }
    @Test void listOrderAndNumericTypesRemainSignificant() {
        var a=new NbtList();a.add(NbtString.of("a"));a.add(NbtString.of("b"));
        var b=new NbtList();b.add(NbtString.of("b"));b.add(NbtString.of("a"));
        assertFalse(Arrays.equals(bytes(a),bytes(b)));
        assertFalse(Arrays.equals(bytes(NbtInt.of(1)),bytes(NbtByte.of((byte)1))));
    }
    @Test void compoundOrderIsStableAndOwnedBytesResistMutation() {
        var a=new NbtCompound();a.putInt("b",2);a.putInt("a",1);
        var b=new NbtCompound();b.putInt("a",1);b.putInt("b",2);
        var g=new Minecraft121SettingsGraph();g.payload(ROOT,a);a.putInt("a",99);
        var expected=bytes(b);var actual=g.finish();assertArrayEquals(expected,actual);
        actual[0]^=1;assertArrayEquals(expected,g.finish());
    }
    @Test void changedPayloadPoisonsGraph() {
        var g=graph();rejects("DATA_NODE_CHANGED",()->g.payload(ROOT,NbtInt.of(2)));
        rejects("GRAPH_FAILED",g::finish);
    }
    @Test void nodeBudgetRejectsBeforeAddingNewNode() {
        var g=limited(1,10,10,10,100,1000,1000,10);g.payload(ROOT,NbtInt.of(1));
        rejects("BUDGET_NODES",()->g.payload(key(Minecraft121SettingsGraph.Kind.REGISTRY,"two"),NbtInt.of(2)));
    }
    @Test void edgeBudgetCountsRepeatedOccurrences() {
        var g=limited(10,1,10,10,100,1000,1000,10);g.payload(ROOT,NbtInt.of(1));
        g.reference(ROOT,"same",ROOT,"root","required");
        rejects("BUDGET_EDGES",()->g.reference(ROOT,"same",ROOT,"root","required"));
    }
    @Test void stateBudgetIncludesAliasAndUse() {
        var g=limited(10,10,1,10,100,1000,1000,10);g.payload(ROOT,NbtInt.of(1));
        g.reference(ROOT,"one",ROOT,"root","single");
        rejects("BUDGET_STATES",()->g.reference(ROOT,"two",ROOT,"root","unknown"));
    }
    @Test void resourceAndDecodeBudgetsRejectBoundaryPlusOne() {
        var g=limited(10,10,10,1,4,5,1000,10);
        g.resource(ROOT);g.resource(ROOT);
        rejects("BUDGET_RESOURCES",()->g.resource(key(Minecraft121SettingsGraph.Kind.TEMPLATE,"two")));
        var h=limited(10,10,10,10,4,5,1000,10);h.decoded(4);h.decoded(1);
        rejects("BUDGET_TOTAL_RAW",()->h.decoded(1));
        rejects("BUDGET_RAW",()->limited(10,10,10,10,4,5,1000,10).decoded(5));
    }
    @Test void canonicalAndDepthBudgetsRejectBeforeUnboundedCopy() {
        var g=limited(10,10,10,10,100,1000,4,10);
        rejects("BUDGET_CANONICAL",()->g.payload(ROOT,NbtInt.of(1)));
        var n=new NbtCompound();var inner=new NbtCompound();inner.putInt("value",1);n.put("inner",inner);
        rejects("BUDGET_DEPTH",()->limited(10,10,10,10,100,1000,1000,1).payload(ROOT,n));
    }
    @Test void unknownNbtAndInvalidIdentifiersFailClosed() {
        rejects("UNSUPPORTED_NBT_TYPE",()->graph().payload(ROOT,NbtEnd.INSTANCE));
        assertThrows(IllegalArgumentException.class,()->new Minecraft121SettingsGraph.Key(
                Minecraft121SettingsGraph.Kind.REGISTRY,"minecraft:settings","implicit"));
    }
    @Test void everyEdgeOccurrenceMustCompleteEvenForSameTargetScopeAndUse() {
        for (String secondPath : new String[]{"first", "second"}) {
            var g=graph(); var target=key(Minecraft121SettingsGraph.Kind.REGISTRY,"shared");
            var first=g.reference(ROOT,"first",target,"root","required");
            g.reference(ROOT,secondPath,target,"root","required");
            g.payload(target,NbtInt.of(2));g.expanded(first);
            rejects("GRAPH_UNCLOSED",g::finish);
        }
    }
    @Test void nativeIdentifierMustBeCanonicalAndExplicit() {
        for (String id : new String[]{"stone", ":stone", "Minecraft:stone", "minecraft:a b"}) {
            assertThrows(IllegalArgumentException.class,()->new Minecraft121SettingsGraph.Key(
                    Minecraft121SettingsGraph.Kind.REGISTRY,"minecraft:settings",id), id);
        }
        for (String id : new String[]{"minecraft:plains", "minecraft:"}) {
            var accepted = new Minecraft121SettingsGraph.Key(Minecraft121SettingsGraph.Kind.REGISTRY,
                    "minecraft:worldgen/biome", id);
            assertEquals(net.minecraft.util.Identifier.of(id).toString(),accepted.id());
        }
    }
    @Test void oversizedEdgeLabelsAreRejectedBeforeRetentionOrSorting() {
        String huge="x".repeat(4096);
        for (int field=0;field<3;field++) {
            var g=limited(10,10,10,10,100,1000,128,10);g.payload(ROOT,NbtInt.of(1));
            String path=field==0?huge:"path", scope=field==1?huge:"scope", use=field==2?huge:"use";
            rejects("BUDGET_CANONICAL",()->g.reference(ROOT,path,ROOT,scope,use));
            rejects("GRAPH_FAILED",g::finish);
        }
        var nbt=new NbtCompound();nbt.putInt(huge,1);nbt.putInt("a",2);
        rejects("BUDGET_CANONICAL",()->limited(10,10,10,10,100,1000,128,10).payload(ROOT,nbt));
    }
    @Test void rejectedInputCannotLeaveAnOlderGraphPublishable() {
        String invalid=String.valueOf((char)0xd800);
        var payloadGraph=graph();
        assertThrows(IllegalArgumentException.class,()->payloadGraph.payload(ROOT,NbtString.of(invalid)));
        rejects("GRAPH_FAILED",payloadGraph::finish);
        for (int field=0;field<3;field++) {
            var g=graph();String path=field==0?invalid:"path",scope=field==1?invalid:"scope",use=field==2?invalid:"use";
            assertThrows(IllegalArgumentException.class,()->g.reference(ROOT,path,ROOT,scope,use));
            rejects("GRAPH_FAILED",g::finish);
        }
        var g=graph();assertThrows(NullPointerException.class,()->g.payload(ROOT,null));
        rejects("GRAPH_FAILED",g::finish);
    }
    @Test void numericAndArrayEncodingHasFixedBigEndianBytes() {
        var hex=java.util.HexFormat.of();
        assertTrue(hex.formatHex(bytes(NbtInt.of(0x01020304))).endsWith("030102030400000000"));
        assertTrue(hex.formatHex(bytes(new NbtIntArray(new int[]{0x01020304,-1})))
                .endsWith("0b0000000201020304ffffffff00000000"));
        assertTrue(hex.formatHex(bytes(new NbtLongArray(new long[]{0x0102030405060708L})))
                .endsWith("0c00000001010203040506070800000000"));
        assertTrue(hex.formatHex(bytes(new NbtByteArray(new byte[]{1,-1})))
                .endsWith("070000000201ff00000000"));
        assertTrue(hex.formatHex(bytes(NbtFloat.of(Float.intBitsToFloat(0x7fc00001))))
                .endsWith("057fc0000100000000"));
        assertTrue(hex.formatHex(bytes(NbtDouble.of(Double.longBitsToDouble(0x7ff8000000000001L))))
                .endsWith("067ff800000000000100000000"));
    }
    @Test void nonAsciiCompoundKeysUseUtf8OrderAndEdgeInsertionOrderIsIrrelevant() {
        var nbt=new NbtCompound();nbt.putInt("😀",2);nbt.putInt("\ue000",1);
        assertTrue(java.util.HexFormat.of().formatHex(bytes(nbt)).endsWith(
                "0a0000000200000003ee8080030000000100000004f09f9880030000000200000000"));
        var first=graph();var a=first.reference(ROOT,"a",ROOT,"root","required");
        var b=first.reference(ROOT,"b",ROOT,"root","required");first.expanded(a);first.expanded(b);
        var second=graph();var d=second.reference(ROOT,"b",ROOT,"root","required");
        var c=second.reference(ROOT,"a",ROOT,"root","required");second.expanded(c);second.expanded(d);
        assertArrayEquals(first.finish(),second.finish());
    }
    private static byte[] bytes(NbtElement value) {
        var g=new Minecraft121SettingsGraph();g.payload(ROOT,value);return g.finish();
    }

    @org.junit.jupiter.api.BeforeAll static void bootstrapRegistryFixture() {
        net.minecraft.SharedConstants.createGameVersion(); net.minecraft.Bootstrap.initialize();
        // ModBlocks的既有class init（註冊3個mod block，M9起含自適應合金）必須在任何test之前觸發，與MembraneStateTest相同：Fabric下Bootstrap不freeze，
        // 但EndFixture等經CombinedDynamicRegistries的toImmutable()會把static registry freeze；之後才init會失敗，並使ModBlocks在此JVM永久不可用。
        dev.quantumchamber.registry.ModBlocks.register();
    }
    private static net.minecraft.registry.RegistryKey<net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters> noiseKey(String id) {
        return net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.NOISE_PARAMETERS, net.minecraft.util.Identifier.of("minecraft",id));
    }
    private static net.minecraft.registry.SimpleRegistry<net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters> noiseRegistry() {
        return noiseRegistry(1.0);
    }
    /** a的唯一amplitude可指定；其餘與noiseRegistry()相同，供獨立registry算出預期bytes。 */
    private static net.minecraft.registry.SimpleRegistry<net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters> noiseRegistry(double amplitudeA) {
        var r=new net.minecraft.registry.SimpleRegistry<>(net.minecraft.registry.RegistryKeys.NOISE_PARAMETERS,com.mojang.serialization.Lifecycle.stable());
        r.add(noiseKey("a"),new net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters(-3,amplitudeA),net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);
        r.add(noiseKey("b"),new net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters(-2,0.5),net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);
        r.freeze(); return r;
    }
    private static Minecraft121RegistryClosure closure(Minecraft121SettingsGraph g, net.minecraft.registry.Registry<?> r) {
        return new Minecraft121RegistryClosure(g,new net.minecraft.registry.DynamicRegistryManager.ImmutableImpl(java.util.List.of(r)),new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of()));
    }
    @Test void typedRegistryEntryCapturesNativeValueAndEveryOccurrence() {
        var r=noiseRegistry(); var g=graph();var c=closure(g,r);
        c.entry(ROOT,"entry",r.getEntry(noiseKey("a")).orElseThrow());c.reference(ROOT,"ordinary",noiseKey("a"));c.drain();
        var actual=g.finish();
        var one=graph();var d=closure(one,r);d.reference(ROOT,"ordinary",noiseKey("a"));d.drain();
        assertFalse(Arrays.equals(actual,one.finish()),"兩個真引用不可被去重");
        var changed=graph();var e=closure(changed,r);e.reference(ROOT,"ordinary",noiseKey("b"));e.drain();
        assertFalse(Arrays.equals(one.finish(),changed.finish()),"原生定義值必須進圖");
    }
    @Test void missingRegistryTargetAndForeignEntryPoisonGraph() {
        var r=noiseRegistry();var g=graph();var c=closure(g,r);c.reference(ROOT,"missing",noiseKey("missing"));
        rejects("REQUIRED_REGISTRY_TARGET_MISSING",c::drain);rejects("GRAPH_FAILED",g::finish);
        var h=graph();var d=closure(h,r);var foreign=noiseRegistry().getEntry(noiseKey("a")).orElseThrow();
        rejects("REGISTRY_ENTRY_OWNER_MISMATCH",()->d.entry(ROOT,"foreign",foreign));rejects("GRAPH_FAILED",h::finish);
    }
    @Test void requiredAbsentTagRejectsWhileOptionalAbsenceIsExplicit() {
        var r=noiseRegistry();var key=net.minecraft.registry.tag.TagKey.of(net.minecraft.registry.RegistryKeys.NOISE_PARAMETERS,net.minecraft.util.Identifier.of("minecraft","none"));
        var g=graph();var c=closure(g,r);c.tag(ROOT,"required",key,true);
        rejects("REQUIRED_TAG_MISSING",c::drain);rejects("GRAPH_FAILED",g::finish);
        var h=graph();var d=closure(h,r);d.tag(ROOT,"optional",key,false);d.drain();assertFalse(Arrays.equals(graph().finish(),h.finish()));
    }
    @Test void unknownNativeRegistryDefinitionFailsClosed() {
        var r=new net.minecraft.registry.SimpleRegistry<net.minecraft.nbt.NbtCompound>(net.minecraft.registry.RegistryKey.ofRegistry(net.minecraft.util.Identifier.of("test","opaque")),com.mojang.serialization.Lifecycle.stable());
        var k=net.minecraft.registry.RegistryKey.of(r.getKey(),net.minecraft.util.Identifier.of("minecraft","a"));r.add(k,new NbtCompound(),net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);r.freeze();
        var g=graph();var c=closure(g,r);c.reference(ROOT,"unknown",k);rejects("UNSUPPORTED_REGISTRY_DEFINITION",c::drain);rejects("GRAPH_FAILED",g::finish);
    }

    private static net.minecraft.registry.SimpleRegistry<net.minecraft.structure.pool.StructurePool> poolRegistry() {
        var r=new net.minecraft.registry.SimpleRegistry<>(net.minecraft.registry.RegistryKeys.TEMPLATE_POOL,com.mojang.serialization.Lifecycle.stable());
        var a=net.minecraft.registry.RegistryKey.of(r.getKey(),net.minecraft.util.Identifier.of("minecraft","a"));
        var b=net.minecraft.registry.RegistryKey.of(r.getKey(),net.minecraft.util.Identifier.of("minecraft","b"));
        var lookup=r.createMutableEntryLookup();var ar=lookup.getOrThrow(a);var br=lookup.getOrThrow(b);
        r.add(a,new net.minecraft.structure.pool.StructurePool(br,java.util.List.of()),net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);
        r.add(b,new net.minecraft.structure.pool.StructurePool(ar,java.util.List.of()),net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);r.freeze();return r;
    }
    @Test void nativeEmptyPoolFallbackCycleIsClosedAndTypedIdsStayDistinct() {
        var r=poolRegistry();var n=noiseRegistry();var g=graph();
        var c=new Minecraft121RegistryClosure(g,new net.minecraft.registry.DynamicRegistryManager.ImmutableImpl(java.util.List.of(r,n)),new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of()));
        c.reference(ROOT,"pool",net.minecraft.registry.RegistryKey.of(r.getKey(),net.minecraft.util.Identifier.of("minecraft","a")));
        c.reference(ROOT,"noise",noiseKey("a"));c.drain();
        var expected=graph();
        var pa=new Minecraft121SettingsGraph.Key(Minecraft121SettingsGraph.Kind.REGISTRY,"minecraft:worldgen/template_pool","minecraft:a");
        var pb=new Minecraft121SettingsGraph.Key(Minecraft121SettingsGraph.Kind.REGISTRY,"minecraft:worldgen/template_pool","minecraft:b");
        var na=new Minecraft121SettingsGraph.Key(Minecraft121SettingsGraph.Kind.REGISTRY,"minecraft:worldgen/noise","minecraft:a");
        var manager=new net.minecraft.registry.DynamicRegistryManager.ImmutableImpl(java.util.List.of(r,n));
        var ops=manager.getOps(NbtOps.INSTANCE);
        expected.payload(pa,net.minecraft.structure.pool.StructurePool.CODEC.encodeStart(ops,r.get(net.minecraft.util.Identifier.ofVanilla("a"))).getOrThrow());
        expected.payload(pb,net.minecraft.structure.pool.StructurePool.CODEC.encodeStart(ops,r.get(net.minecraft.util.Identifier.ofVanilla("b"))).getOrThrow());
        expected.payload(na,net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters.CODEC.encodeStart(ops,n.get(noiseKey("a"))).getOrThrow());
        expected.expanded(expected.reference(ROOT,"pool",pa,"ordinary","required"));
        expected.expanded(expected.reference(ROOT,"noise",na,"ordinary","required"));
        expected.expanded(expected.reference(pa,"fallback",pb,"ordinary","pool-fallback"));
        expected.expanded(expected.reference(pb,"fallback",pa,"ordinary","pool-fallback"));
        assertArrayEquals(expected.finish(),g.finish(),"兩個typed registry與兩條循環邊皆須完整");
    }
    private static net.minecraft.structure.pool.alias.StructurePoolAliasBinding directAlias(String source,String target) {
        return net.minecraft.structure.pool.alias.StructurePoolAliasBinding.direct(
                net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.TEMPLATE_POOL,net.minecraft.util.Identifier.of("minecraft",source)),
                net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.TEMPLATE_POOL,net.minecraft.util.Identifier.of("minecraft",target)));
    }
    @Test void aliasSourceIsSymbolicOnlyForItsOwnOccurrence() {
        var r=poolRegistry();var g=graph();var c=closure(g,r);
        net.minecraft.structure.pool.alias.StructurePoolAliasBinding binding=directAlias("missing","a");
        c.alias(ROOT,"mapping",binding);c.drain();assertTrue(g.finish().length>graph().finish().length);
        var h=graph();var d=closure(h,r);d.alias(ROOT,"mapping",binding);
        d.reference(ROOT,"ordinary",net.minecraft.registry.RegistryKey.of(r.getKey(),net.minecraft.util.Identifier.of("minecraft","missing")));
        rejects("REQUIRED_REGISTRY_TARGET_MISSING",d::drain);rejects("GRAPH_FAILED",h::finish);
    }
    @Test void aliasTargetsRemainRequiredIncludingSourceIdUsedAsTarget() {
        var g=graph();var c=closure(g,poolRegistry());
        c.alias(ROOT,"mapping",directAlias("missing","missing"));
        rejects("REQUIRED_REGISTRY_TARGET_MISSING",c::drain);
    }
    @Test void tagOrderAndPresentEmptyDifferFromAbsent(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
        var key=net.minecraft.registry.tag.TagKey.of(net.minecraft.registry.RegistryKeys.NOISE_PARAMETERS,net.minecraft.util.Identifier.of("minecraft","a"));
        var tagFile=temp.resolve("data/minecraft/"+net.minecraft.registry.RegistryKeys.getTagPath(key.registry())+"/a.json");
        java.nio.file.Files.createDirectories(tagFile.getParent());java.nio.file.Files.writeString(tagFile,"{\"values\":[]}");
        var info=new net.minecraft.resource.ResourcePackInfo("fixture",net.minecraft.text.Text.literal("fixture"),net.minecraft.resource.ResourcePackSource.NONE,java.util.Optional.empty());
        try(var rm=new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of(new net.minecraft.resource.DirectoryResourcePack(info,temp)))) {
            byte[][] values=new byte[3][];
            for(int mode=0;mode<3;mode++) {
                var r=noiseRegistry();var a=r.getEntry(noiseKey("a")).orElseThrow();var b=r.getEntry(noiseKey("b")).orElseThrow();
                java.util.List<net.minecraft.registry.entry.RegistryEntry<net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters>> members=mode==0?java.util.List.of(a,b):mode==1?java.util.List.of(b,a):java.util.List.of();
                java.nio.file.Files.writeString(tagFile,mode==0?"{\"values\":[\"minecraft:a\",\"minecraft:b\"]}":mode==1?"{\"values\":[\"minecraft:b\",\"minecraft:a\"]}":"{\"values\":[]}");
                var loader=new net.minecraft.registry.tag.TagGroupLoader<net.minecraft.registry.entry.RegistryEntry<net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters>>(
                        id->r.getEntry(net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.NOISE_PARAMETERS,id)).map(x->x),net.minecraft.registry.RegistryKeys.getTagPath(key.registry()));
                var loaded=java.util.List.copyOf(loader.load(rm).get(key.id()));assertEquals(members,loaded);
                r.populateTags(java.util.Map.of(key,loaded));var g=graph();var c=new Minecraft121RegistryClosure(g,new net.minecraft.registry.DynamicRegistryManager.ImmutableImpl(java.util.List.of(r)),rm);
                c.tag(ROOT,"tag",key,false);c.reference(ROOT,"ordinary",noiseKey("a"));c.drain();values[mode]=g.finish();
            }
            assertFalse(Arrays.equals(values[0],values[1]),"原生成員次序不得排序");
            var h=graph();var d=closure(h,noiseRegistry());d.tag(ROOT,"tag",key,false);d.reference(ROOT,"ordinary",noiseKey("a"));d.drain();
            assertFalse(Arrays.equals(values[2],h.finish()),"存在空tag與來源缺失必須可區分");
        }
    }
    @Test void closureQueueUsesGraphBudgetAndCannotRecoverAfterFailure() {
        var g=limited(10,1,10,10,100,1000,2000,10);g.payload(ROOT,NbtInt.of(1));var c=closure(g,noiseRegistry());
        c.reference(ROOT,"one",noiseKey("a"));rejects("BUDGET_EDGES",()->c.reference(ROOT,"two",noiseKey("a")));
        rejects("GRAPH_FAILED",c::drain);rejects("GRAPH_FAILED",g::finish);
    }

    /** 以獨立registry擷取a（amplitude指定）的完整圖bytes，作為比對基準。 */
    private static byte[] independentNoiseBytes(double amplitudeA) {
        var g=graph();var c=closure(g,noiseRegistry(amplitudeA));c.reference(ROOT,"value",noiseKey("a"));c.drain();return g.finish();
    }
    @Test void sameTypedIdChangedNativeValueChangesOwnedBytes() {
        var r=noiseRegistry();var g=graph();var c=closure(g,r);c.reference(ROOT,"value",noiseKey("a"));c.drain();
        // finish結果會快取：先drain、再改原生值，最後才第一次finish；舊圖若仍讀可變來源才會被抓到。
        r.get(noiseKey("a")).amplitudes().set(0,0.25);
        var original=independentNoiseBytes(1.0);var changed=independentNoiseBytes(0.25);
        assertFalse(Arrays.equals(original,changed),"fixture的兩個amplitude須產生不同bytes");
        assertArrayEquals(original,g.finish(),"drain時的原生值須已由舊圖擁有");
        var h=graph();var d=closure(h,r);d.reference(ROOT,"value",noiseKey("a"));d.drain();
        assertArrayEquals(changed,h.finish(),"同id的新原生內容不得沿用舊payload，新closure須反映新值");
    }

    @Test void endNativeBridgesHitRealOwnersAndOwnSealBytes() throws Exception {
        var end=net.minecraft.world.gen.densityfunction.DensityFunctionTypes.endIslands(0L);
        var access=assertInstanceOf(Minecraft121NativeValueContracts.EndStateAccess.class,end);
        var state=access.quantumchamber$captureEndState();assertEquals(2076,state.bytes().length);
        var sampler=nativeField(end,"sampler").get(end);var expected=java.nio.ByteBuffer.allocate(2076);
        for(String name:java.util.List.of("originX","originY","originZ"))expected.putLong(Double.doubleToRawLongBits(nativeField(sampler,name).getDouble(sampler)));
        var permutation=(int[])nativeField(sampler,"permutation").get(sampler);expected.putInt(512);for(int element:permutation)expected.putInt(element);
        assertArrayEquals(expected.array(),state.bytes(),"三origin與全部512個int須逐byte一致");
        assertTrue(state.sameIdentity(access.quantumchamber$captureEndState()));
        var copy=state.bytes();copy[0]^=1;assertArrayEquals(access.quantumchamber$captureEndState().bytes(),state.bytes());
        var rebuilt=(Minecraft121NativeValueContracts.EndStateAccess)net.minecraft.world.gen.densityfunction.DensityFunctionTypes.endIslands(0L);
        var other=rebuilt.quantumchamber$captureEndState();assertTrue(state.independentIdentity(other));assertArrayEquals(state.bytes(),other.bytes());
        var binary=net.minecraft.world.gen.densityfunction.DensityFunctionTypes.add(end,net.minecraft.world.gen.densityfunction.DensityFunctionTypes.cache2d(end));
        var binaryAccess=assertInstanceOf(dev.quantumchamber.mixin.DensityBinarySettingsAccess.class,binary);
        assertSame(end,binaryAccess.quantumchamber$argument1());
    }
    @Test void nativeSealCopiesBothDirectionsAndUsesIdentityNotEquals() {
        var first=new String("same");var equal=new String("same");byte[] input={1,2,3};
        var seal=Minecraft121NativeValueContracts.SimplexStateSeal.capture(first,input);input[0]=99;
        var output=seal.bytes();output[1]=99;assertArrayEquals(new byte[]{1,2,3},seal.bytes());
        assertTrue(seal.sameIdentity(Minecraft121NativeValueContracts.SimplexStateSeal.capture(first,input)));
        assertTrue(seal.independentIdentity(Minecraft121NativeValueContracts.SimplexStateSeal.capture(equal,input)));
    }

    private static final net.minecraft.registry.RegistryKey<net.minecraft.world.gen.chunk.ChunkGeneratorSettings> END_SETTINGS=
            net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.CHUNK_GENERATOR_SETTINGS,net.minecraft.util.Identifier.ofVanilla("end"));
    private static final net.minecraft.registry.RegistryKey<net.minecraft.world.gen.densityfunction.DensityFunction> END_SLOPED=
            net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION,net.minecraft.util.Identifier.ofVanilla("end/sloped_cheese"));
    private record EndFixture(net.minecraft.resource.LifecycledResourceManagerImpl resources,net.minecraft.registry.DynamicRegistryManager.Immutable registries) implements AutoCloseable {
        static EndFixture load() {
            var rm=new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,
                    java.util.List.of(net.minecraft.resource.VanillaDataPackProvider.createDefaultPack()));
            try {
                var combined=net.minecraft.registry.ServerDynamicRegistryType.createCombinedDynamicRegistries();
                var worldgen=net.minecraft.registry.RegistryLoader.loadFromResource(rm,
                        combined.getPrecedingRegistryManagers(net.minecraft.registry.ServerDynamicRegistryType.WORLDGEN),
                        net.minecraft.registry.RegistryLoader.DYNAMIC_REGISTRIES);
                return new EndFixture(rm,worldgen);
            } catch(RuntimeException|Error failure) { rm.close();throw failure; }
        }
        Object settings() { return registries.get(net.minecraft.registry.RegistryKeys.CHUNK_GENERATOR_SETTINGS).get(END_SETTINGS); }
        Object sloped() { return registries.get(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION).get(END_SLOPED); }
        public void close() { resources.close(); }
    }
    @Test void fixedNativeEndTwoRoutesCaptureOwnedSimplexState() {
        try(var f=EndFixture.load()) {
            var g=graph();var nativeValues=new Minecraft121NativeValueContracts(g,f.registries(),f.resources());
            var captured=(NbtCompound)nativeValues.capture(END_SETTINGS,f.settings());
            var states=captured.getList("EndStates",NbtElement.BYTE_ARRAY_TYPE);assertEquals(2,states.size());
            for(var state:states)assertEquals(2076,((NbtByteArray)state).getByteArray().length);
            assertArrayEquals(((NbtByteArray)states.get(0)).getByteArray(),((NbtByteArray)states.get(1)).getByteArray());
            var dependent=(NbtCompound)nativeValues.capture(END_SLOPED,f.sloped());
            assertEquals(2076,dependent.getByteArray("EndState").length);
        }
    }

    private static net.minecraft.world.gen.densityfunction.DensityFunction endEndpoint(EndFixture f) {
        var settings=(net.minecraft.world.gen.chunk.ChunkGeneratorSettings)f.settings();
        var wrapping=(net.minecraft.world.gen.densityfunction.DensityFunctionTypes.Wrapper)
                ((net.minecraft.world.gen.densityfunction.DensityFunctionTypes.RegistryEntryHolder)settings.noiseRouter().erosion()).function().value();
        return ((net.minecraft.world.gen.densityfunction.DensityFunctionTypes.RegistryEntryHolder)wrapping.wrapped()).function().value();
    }
    private static java.lang.reflect.Field nativeField(Object owner,String name) throws Exception {
        var field=owner.getClass().getDeclaredField(name);field.setAccessible(true);return field;
    }
    private static Minecraft121SettingsGraph.Key nativeNode(net.minecraft.registry.RegistryKey<?> key) {
        return new Minecraft121SettingsGraph.Key(Minecraft121SettingsGraph.Kind.REGISTRY,key.getRegistry().toString(),key.getValue().toString());
    }
    @Test void endLocalCaptureRetainsFourTypedRequiredEdgesButCannotFinishWholeGraph() {
        try(var f=EndFixture.load()) {
            var g=graph();var edges=new java.util.ArrayList<String>();
            var values=new Minecraft121NativeValueContracts(g,f.registries(),f.resources(),(occurrence,key)->edges.add(key.getValue().toString()));
            g.payload(nativeNode(END_SETTINGS),values.capture(END_SETTINGS,f.settings()));
            g.payload(nativeNode(END_SLOPED),values.capture(END_SLOPED,f.sloped()));
            assertEquals(java.util.List.of("minecraft:end/sloped_cheese","minecraft:end/sloped_cheese","minecraft:end/base_3d_noise","minecraft:end/base_3d_noise"),edges);
            rejects("GRAPH_UNCLOSED",g::finish);
            var h=graph();var closure=new Minecraft121RegistryClosure(h,f.registries(),f.resources());
            closure.reference(ROOT,"end",END_SETTINGS);closure.drain();
            assertTrue(h.finish().length>1000,"只閉合此局部End子圖，不代表三role或snapshot");
        }
    }
    @Test void endRejectsForeignOwnerAndUnscopedNativeValues() {
        try(var f=EndFixture.load();var foreign=EndFixture.load()) {
            var g=graph();var values=new Minecraft121NativeValueContracts(g,f.registries(),f.resources());
            rejects("NATIVE_DEFINITION_OWNER",()->values.capture(END_SETTINGS,foreign.settings()));rejects("GRAPH_FAILED",g::finish);
            for(Object value:java.util.List.of(net.minecraft.world.gen.densityfunction.DensityFunctionTypes.endIslands(0L),
                    new net.minecraft.util.math.noise.SimplexNoiseSampler(new net.minecraft.util.math.random.CheckedRandom(0L)),new Object())) {
                var h=graph();var isolated=new Minecraft121NativeValueContracts(h,f.registries(),f.resources());
                rejects("NATIVE_DEFINITION_OWNER",()->isolated.capture(END_SETTINGS,value));rejects("GRAPH_FAILED",h::finish);
            }
            var unknown=net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION,net.minecraft.util.Identifier.ofVanilla("end/base_3d_noise"));
            rejects("NATIVE_DEFINITION_OWNER",()->new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources()).capture(unknown,f.sloped()));
            var unsupported=net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION,net.minecraft.util.Identifier.ofVanilla("end/unknown"));
            rejects("UNSUPPORTED_NATIVE_VALUE",()->new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources()).capture(unsupported,f.sloped()));
        }
    }
    @Test void endStateDriftAtLastPermutationIndexIsRejectedAndOriginalArrayIsNotPublished() throws Exception {
        try(var f=EndFixture.load()) {
            var endpoint=endEndpoint(f);var sampler=nativeField(endpoint,"sampler").get(endpoint);
            var array=(int[])nativeField(sampler,"permutation").get(sampler);int old=array[511];
            try {
                array[511]^=1;var g=graph();var values=new Minecraft121NativeValueContracts(g,f.registries(),f.resources());
                rejects("NATIVE_END_SIMPLEX_STATE_MISMATCH",()->values.capture(END_SETTINGS,f.settings()));rejects("GRAPH_FAILED",g::finish);
            } finally { array[511]=old; }
        }
    }
    @Test void endOriginRawBitsAndPermutationShapeAreValidated() throws Exception {
        try(var f=EndFixture.load()) {
            var endpoint=endEndpoint(f);var sampler=nativeField(endpoint,"sampler").get(endpoint);var origin=nativeField(sampler,"originX");double old=origin.getDouble(sampler);
            try {
                origin.setDouble(sampler,Double.longBitsToDouble(Double.doubleToRawLongBits(old)^1));
                rejects("NATIVE_END_SIMPLEX_STATE_MISMATCH",()->new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources()).capture(END_SETTINGS,f.settings()));
            } finally { origin.setDouble(sampler,old); }
            var permutation=nativeField(sampler,"permutation");Object original=permutation.get(sampler);
            try { permutation.set(sampler,new int[511]);rejects("NATIVE_END_SIMPLEX_SHAPE",()->new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources()).capture(END_SETTINGS,f.settings())); }
            finally { permutation.set(sampler,original); }
        }
    }
    @Test void slopedCaptureRechecksOriginalSamplerAndArrayIdentity() throws Exception {
        try(var f=EndFixture.load()) {
            var endpoint=endEndpoint(f);var samplerField=nativeField(endpoint,"sampler");var sampler=samplerField.get(endpoint);
            var arrayField=nativeField(sampler,"permutation");int[] original=(int[])arrayField.get(sampler);
            var values=new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources());values.capture(END_SETTINGS,f.settings());
            try { arrayField.set(sampler,original.clone());rejects("NATIVE_END_ORIGINAL_IDENTITY_CHANGED",()->values.capture(END_SLOPED,f.sloped())); }
            finally { arrayField.set(sampler,original); }
            var second=new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources());second.capture(END_SETTINGS,f.settings());
            var rebuilt=net.minecraft.world.gen.densityfunction.DensityFunctionTypes.endIslands(0L);
            try { samplerField.set(endpoint,nativeField(rebuilt,"sampler").get(rebuilt));rejects("NATIVE_END_ORIGINAL_IDENTITY_CHANGED",()->second.capture(END_SLOPED,f.sloped())); }
            finally { samplerField.set(endpoint,sampler); }
        }
    }
    @Test void fixedEndCodecIdentityDriftIsRejected() throws Exception {
        try(var f=EndFixture.load()) {
            var entry=net.minecraft.registry.Registries.DENSITY_FUNCTION_TYPE.getEntry(net.minecraft.util.Identifier.ofVanilla("end_islands")).orElseThrow();
            var value=nativeField(entry,"value");Object before=value.get(entry);
            try {
                value.set(entry,net.minecraft.registry.Registries.DENSITY_FUNCTION_TYPE.get(net.minecraft.util.Identifier.ofVanilla("add")));
                rejects("NATIVE_END_CODEC_OWNER",()->new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources()).capture(END_SETTINGS,f.settings()));
            } finally { value.set(entry,before); }
        }
    }
    @Test void repeatedEndCaptureChargesStateAndSourceForEveryOccurrence() {
        try(var f=EndFixture.load()) {
            var g=limited(100,100,100,100,8388608,20000,268435456,128);g.payload(ROOT,NbtInt.of(1));
            var values=new Minecraft121NativeValueContracts(g,f.registries(),f.resources());values.capture(END_SETTINGS,f.settings());
            rejects("BUDGET_TOTAL_RAW",()->values.capture(END_SETTINGS,f.settings()));rejects("GRAPH_FAILED",g::finish);
        }
    }
    @Test void endSourceWinnerCannotBeReplacedByAnIdenticalNamedOverlay(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
        try(var f=EndFixture.load()) {
            var id=net.minecraft.util.Identifier.ofVanilla("worldgen/noise_settings/end.json");byte[] raw;
            try(var in=f.resources().getResource(id).orElseThrow().getInputStream()) { raw=in.readAllBytes(); }
            var path=temp.resolve("data/minecraft/worldgen/noise_settings/end.json");java.nio.file.Files.createDirectories(path.getParent());java.nio.file.Files.write(path,raw);
            var info=new net.minecraft.resource.ResourcePackInfo("vanilla",net.minecraft.text.Text.literal("vanilla"),net.minecraft.resource.ResourcePackSource.NONE,java.util.Optional.empty());
            try(var overlay=new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of(new net.minecraft.resource.DirectoryResourcePack(info,temp)))) {
                rejects("UNSUPPORTED_END_SOURCE_WINNER",()->new Minecraft121NativeValueContracts(graph(),f.registries(),overlay).capture(END_SETTINGS,f.settings()));
            }
        }
    }

    @Test void slopedDirectAndReferenceShapesCannotBeSwapped() throws Exception {
        try(var f=EndFixture.load()) {
            var registry=f.registries().get(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION);
            var entry=registry.getEntry(END_SLOPED).orElseThrow();Object original=entry.value();var field=nativeField(entry,"value");
            var binary=(dev.quantumchamber.mixin.DensityBinarySettingsAccess)original;
            for(int mode=0;mode<2;mode++) {
                var values=new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources());values.capture(END_SETTINGS,f.settings());
                var bad=mode==0?net.minecraft.world.gen.densityfunction.DensityFunctionTypes.add(binary.quantumchamber$argument2(),binary.quantumchamber$argument2()):
                        net.minecraft.world.gen.densityfunction.DensityFunctionTypes.add(binary.quantumchamber$argument1(),binary.quantumchamber$argument1());
                try { field.set(entry,bad);String expected=mode==0?"END_OWNER_PATH_UNRESOLVED":"END_DEPENDENCY_ARGUMENT2_SHAPE";
                    rejects(expected,()->values.capture(END_SLOPED,bad)); }
                finally { field.set(entry,original); }
            }
        }
    }
    @Test @SuppressWarnings("unchecked") void slopedOrdinaryBaseReferenceRemainsRequired() throws Exception {
        try(var f=EndFixture.load()) {
            var registry=f.registries().get(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION);
            var base=net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION,net.minecraft.util.Identifier.ofVanilla("end/base_3d_noise"));
            var entries=(java.util.Map<Object,Object>)nativeField(registry,"keyToEntry").get(registry);
            var g=graph();var values=new Minecraft121NativeValueContracts(g,f.registries(),f.resources());values.capture(END_SETTINGS,f.settings());
            Object removed=entries.remove(base);assertNotNull(removed);
            try { rejects("REQUIRED_REGISTRY_TARGET_MISSING",()->values.capture(END_SLOPED,f.sloped()));rejects("GRAPH_FAILED",g::finish); }
            finally { entries.put(base,removed); }
        }
    }
    @Test void terminalSourceReadCannotHideAnArrayIdentityChange() throws Exception {
        try(var f=EndFixture.load()) {
            var endpoint=endEndpoint(f);var sampler=nativeField(endpoint,"sampler").get(endpoint);
            var field=nativeField(sampler,"permutation");int[] original=(int[])field.get(sampler);
            var calls=new java.util.concurrent.atomic.AtomicInteger();
            var resources=(net.minecraft.resource.ResourceManager)java.lang.reflect.Proxy.newProxyInstance(
                    getClass().getClassLoader(),new Class<?>[]{net.minecraft.resource.ResourceManager.class},(proxy,method,args)->{
                        if(method.getName().equals("getResource") && calls.incrementAndGet()==2)field.set(sampler,original.clone());
                        return method.invoke(f.resources(),args);
                    });
            var g=graph();var values=new Minecraft121NativeValueContracts(g,f.registries(),resources);
            try { rejects("NATIVE_END_ORIGINAL_IDENTITY_CHANGED",()->values.capture(END_SETTINGS,f.settings()));rejects("GRAPH_FAILED",g::finish); }
            finally { field.set(sampler,original); }
        }
    }

    @Test void exactEndSourceBytesAreCheckedEvenWithNativePackIdentity() throws Exception {
        try(var f=EndFixture.load()) {
            var resources=(net.minecraft.resource.ResourceManager)java.lang.reflect.Proxy.newProxyInstance(
                    getClass().getClassLoader(),new Class<?>[]{net.minecraft.resource.ResourceManager.class},(proxy,method,args)->{
                        if(method.getName().equals("getResource")) {
                            var actual=f.resources().getResource((net.minecraft.util.Identifier)args[0]).orElseThrow();
                            byte[] bytes;try(var in=actual.getInputStream()) { bytes=in.readAllBytes(); }bytes[0]^=1;
                            return java.util.Optional.of(new net.minecraft.resource.Resource(actual.getPack(),()->new java.io.ByteArrayInputStream(bytes)));
                        }
                        return method.invoke(f.resources(),args);
                    });
            rejects("UNSUPPORTED_END_SOURCE",()->new Minecraft121NativeValueContracts(graph(),f.registries(),resources).capture(END_SETTINGS,f.settings()));
        }
    }

    @Test void slopedTerminalReadMustRecheckTheRegistryRootIdentity() throws Exception {
        try(var f=EndFixture.load()) {
            var entry=f.registries().get(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION).getEntry(END_SLOPED).orElseThrow();
            Object original=entry.value();var field=nativeField(entry,"value");var args=(dev.quantumchamber.mixin.DensityBinarySettingsAccess)original;
            var replacement=net.minecraft.world.gen.densityfunction.DensityFunctionTypes.add(args.quantumchamber$argument1(),args.quantumchamber$argument2());
            assertNotSame(original,replacement);var calls=new java.util.concurrent.atomic.AtomicInteger();
            var resources=(net.minecraft.resource.ResourceManager)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{net.minecraft.resource.ResourceManager.class},(proxy,method,arguments)->{
                        if(method.getName().equals("getResource") && calls.incrementAndGet()==4)field.set(entry,replacement);
                        return method.invoke(f.resources(),arguments);
                    });
            var g=graph();var values=new Minecraft121NativeValueContracts(g,f.registries(),resources);values.capture(END_SETTINGS,f.settings());
            try { rejects("NATIVE_END_ORIGINAL_IDENTITY_CHANGED",()->values.capture(END_SLOPED,original));rejects("GRAPH_FAILED",g::finish); }
            finally { field.set(entry,original); }
        }
    }

    @Test void repeatedEndNativeStateAlsoConsumesCanonicalBudget() {
        try(var f=EndFixture.load()) {
            var g=limited(100,100,100,100,8388608,134217728,8000,128);g.payload(ROOT,NbtInt.of(1));
            var values=new Minecraft121NativeValueContracts(g,f.registries(),f.resources());
            values.capture(END_SETTINGS,f.settings());
            rejects("BUDGET_CANONICAL",()->values.capture(END_SETTINGS,f.settings()));rejects("GRAPH_FAILED",g::finish);
        }
    }

    @Test void nativeStateBudgetIsSeparateAndLeavesCanonicalOutputUnchanged() {
        byte[] original=graph().finish();long cap=original.length+2076L;
        var g=limited(10,10,10,10,8388608,134217728,cap,128);g.payload(ROOT,NbtInt.of(1));g.nativeState(2076);
        assertArrayEquals(original,g.finish());
        var h=limited(10,10,10,10,8388608,134217728,cap,128);h.payload(ROOT,NbtInt.of(1));h.nativeState(2076);
        rejects("BUDGET_CANONICAL",()->h.nativeState(1));rejects("GRAPH_FAILED",h::finish);
    }
    @Test void laterPayloadAndEdgesRespectAlreadyChargedNativeState() {
        long cap=graph().finish().length+2076L;
        for(boolean payload:java.util.List.of(true,false)) {
            var g=limited(10,10,10,10,8388608,134217728,cap,128);g.payload(ROOT,NbtInt.of(1));g.nativeState(2076);
            rejects("BUDGET_CANONICAL",()->{if(payload)g.payload(key(Minecraft121SettingsGraph.Kind.REGISTRY,"later"),NbtInt.of(2));
                else g.reference(ROOT,"later",ROOT,"ordinary","required");});rejects("GRAPH_FAILED",g::finish);
        }
    }
    @Test void nativeStateRejectsNegativeAndOverflowBeforeReuse() {
        for(long bytes:new long[]{-1,Long.MAX_VALUE}) {
            var g=graph();rejects(bytes<0?"BUDGET_NATIVE_STATE":"BUDGET_CANONICAL",()->g.nativeState(bytes));rejects("GRAPH_FAILED",g::finish);
        }
    }
    private static final net.minecraft.registry.RegistryKey<net.minecraft.world.gen.densityfunction.DensityFunction> END_BASE=
            net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION,net.minecraft.util.Identifier.ofVanilla("end/base_3d_noise"));
    private static net.minecraft.util.math.noise.InterpolatedNoiseSampler baseSampler(EndFixture f) {
        return (net.minecraft.util.math.noise.InterpolatedNoiseSampler)f.registries().get(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION).get(END_BASE);
    }
    private static Minecraft121NativeValueContracts.SamplerStateSeal samplerSeal(Object sampler) {
        return ((Minecraft121NativeValueContracts.InterpolatedStateAccess)sampler).quantumchamber$captureInterpolatedState();
    }
    private static net.minecraft.util.math.noise.PerlinNoiseSampler[] lowerSlots(Object sampler) throws Exception {
        return (net.minecraft.util.math.noise.PerlinNoiseSampler[])nativeField(nativeField(sampler,"lowerInterpolatedNoise").get(sampler),"octaveSamplers")
                .get(nativeField(sampler,"lowerInterpolatedNoise").get(sampler));
    }
    @Test void samplerBridgesHitAllThreeNativeClassesBeforeBehaviorTests() throws Exception {
        try(var f=EndFixture.load()) {
            var sampler=baseSampler(f);assertInstanceOf(Minecraft121NativeValueContracts.InterpolatedStateAccess.class,sampler);
            for(String name:java.util.List.of("lowerInterpolatedNoise","upperInterpolatedNoise","interpolationNoise")) {
                var octave=nativeField(sampler,name).get(sampler);assertInstanceOf(Minecraft121NativeValueContracts.OctaveStateAccess.class,octave);
                for(var perlin:(Object[])nativeField(octave,"octaveSamplers").get(octave))
                    if(perlin!=null)assertInstanceOf(Minecraft121NativeValueContracts.PerlinStateAccess.class,perlin);
            }
            var state=samplerSeal(sampler);assertTrue(state.bytes().length>1000);
            assertTrue(state.sameIdentity(samplerSeal(sampler)));
            var codec=net.minecraft.util.math.noise.InterpolatedNoiseSampler.CODEC.codec().codec();
            var encoded=codec.encodeStart(NbtOps.INSTANCE,sampler).getOrThrow();
            var rebuilt=codec.parse(NbtOps.INSTANCE,encoded).getOrThrow();
            assertTrue(state.independentIdentity(samplerSeal(rebuilt)));
            assertArrayEquals(state.bytes(),samplerSeal(rebuilt).bytes());
        }
    }
    @Test void baseSamplerCapturesRawStateAndOnlyClosesItsRequiredNode() {
        try(var f=EndFixture.load()) {
            var g=graph();var values=new Minecraft121NativeValueContracts(g,f.registries(),f.resources());
            var captured=(NbtCompound)values.capture(END_BASE,baseSampler(f));
            assertArrayEquals(samplerSeal(baseSampler(f)).bytes(),captured.getByteArray("SamplerState"));
            assertTrue(captured.contains("NativeCodec"));
            var occurrence=g.reference(ROOT,"base",nativeNode(END_BASE),"ordinary","required");
            g.payload(nativeNode(END_BASE),captured);g.expanded(occurrence);assertTrue(g.finish().length>1000);
        }
    }
    @FunctionalInterface private interface SamplerMutation { void run(Object sampler) throws Exception; }
    private void samplerRejects(SamplerMutation mutation,String expected) throws Exception {
        try(var f=EndFixture.load()) {
            var sampler=baseSampler(f);mutation.run(sampler);var g=graph();
            rejects(expected,()->new Minecraft121NativeValueContracts(g,f.registries(),f.resources()).capture(END_BASE,sampler));
            rejects("GRAPH_FAILED",g::finish);
        }
    }
    @Test void samplerCase10RandomizedTreeRejectsDespiteSameCodec() throws Exception {
        try(var f=EndFixture.load()) {
            var sampler=baseSampler(f);var random=sampler.copyWithRandom(new net.minecraft.util.math.random.CheckedRandom(7));
            var entry=f.registries().get(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION).getEntry(END_BASE).orElseThrow();
            var field=nativeField(entry,"value");field.set(entry,random);
            try { rejects("NATIVE_SAMPLER_REBUILD_MISMATCH",()->new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources()).capture(END_BASE,random)); }
            finally { field.set(entry,sampler); }
        }
    }
    @Test void samplerCase11PermutationMutationRejects() throws Exception {
        samplerRejects(s->{var p=lowerSlots(s)[0];((byte[])nativeField(p,"permutation").get(p))[0]^=1;},"NATIVE_SAMPLER_REBUILD_MISMATCH");
    }
    @Test void samplerCase12OriginMutationRejects() throws Exception {
        samplerRejects(s->{var p=lowerSlots(s)[0];var field=nativeField(p,"originX");field.setDouble(p,field.getDouble(p)+1);},"NATIVE_SAMPLER_REBUILD_MISMATCH");
    }
    @Test void samplerCase13NullSlotMutationRejects() throws Exception {
        samplerRejects(s->lowerSlots(s)[0]=null,"NATIVE_SAMPLER_REBUILD_MISMATCH");
    }
    @Test void samplerCase39SixtyFiveSlotsRejectBeforeCapture() throws Exception {
        samplerRejects(s->{var o=nativeField(s,"lowerInterpolatedNoise").get(s);nativeField(o,"octaveSamplers").set(o,java.util.Arrays.copyOf(lowerSlots(s),65));},"BUDGET_NATIVE_OCTAVES");
    }
    @Test void samplerCase40Permutation257RejectBeforeCapture() throws Exception {
        samplerRejects(s->{var p=lowerSlots(s)[0];nativeField(p,"permutation").set(p,new byte[257]);},"NATIVE_PERMUTATION_SHAPE");
    }

    @Test void samplerSealClonesNestedIdentityVectorsAndBytesBothDirections() {
        Object owner=new Object(), array=new Object(), childOwner=new Object(), childArray=new Object();
        byte[] childBytes={1,2}, bytes={3,4};
        var child=Minecraft121NativeValueContracts.SamplerStateSeal.capture(childOwner,childArray,new Object[0],new Minecraft121NativeValueContracts.SamplerStateSeal[0],childBytes);
        Object[] identities={childOwner,null};var children=new Minecraft121NativeValueContracts.SamplerStateSeal[]{child,null};
        var seal=Minecraft121NativeValueContracts.SamplerStateSeal.capture(owner,array,identities,children,bytes);
        identities[0]=new Object();children[0]=null;childBytes[0]=9;bytes[0]=9;
        var original=Minecraft121NativeValueContracts.SamplerStateSeal.capture(owner,array,new Object[]{childOwner,null},
                new Minecraft121NativeValueContracts.SamplerStateSeal[]{child,null},new byte[]{3,4});
        assertTrue(seal.sameIdentity(original));assertArrayEquals(new byte[]{1,2},child.bytes());
        byte[] out=seal.bytes();out[0]=8;assertArrayEquals(new byte[]{3,4},seal.bytes());
    }
    private static byte[] rawSamplerOracle(Object sampler,int level) throws Exception {
        var buffer=new java.io.ByteArrayOutputStream();var out=new java.io.DataOutputStream(buffer);
        if(level==0) {
            for(String field:java.util.List.of("xzScale","yScale","xzFactor","yFactor","smearScaleMultiplier","scaledXzScale","scaledYScale","maxValue"))
                out.writeLong(Double.doubleToRawLongBits(nativeField(sampler,field).getDouble(sampler)));
            for(String field:java.util.List.of("lowerInterpolatedNoise","upperInterpolatedNoise","interpolationNoise")) {
                byte[] child=rawSamplerOracle(nativeField(sampler,field).get(sampler),1);out.writeInt(child.length);out.write(child);
            }
        } else if(level==1) {
            out.writeInt(nativeField(sampler,"firstOctave").getInt(sampler));
            var amplitudes=(it.unimi.dsi.fastutil.doubles.DoubleList)nativeField(sampler,"amplitudes").get(sampler);
            out.writeInt(amplitudes.size());for(double value:amplitudes)out.writeLong(Double.doubleToRawLongBits(value));
            for(String field:java.util.List.of("persistence","lacunarity","maxValue"))out.writeLong(Double.doubleToRawLongBits(nativeField(sampler,field).getDouble(sampler)));
            var slots=(Object[])nativeField(sampler,"octaveSamplers").get(sampler);out.writeInt(slots.length);
            for(Object slot:slots){out.writeByte(slot==null?0:1);if(slot!=null)out.write(rawSamplerOracle(slot,2));}
        } else {
            for(String field:java.util.List.of("originX","originY","originZ"))out.writeLong(Double.doubleToRawLongBits(nativeField(sampler,field).getDouble(sampler)));
            byte[] permutation=(byte[])nativeField(sampler,"permutation").get(sampler);out.writeInt(permutation.length);out.write(permutation);
        }
        return buffer.toByteArray();
    }
    @Test void samplerSealMatchesAllRawFieldsAndPreservesNullSlotOrder() throws Exception {
        try(var f=EndFixture.load()) {
            var sampler=baseSampler(f);assertArrayEquals(rawSamplerOracle(sampler,0),samplerSeal(sampler).bytes());
            var slots=lowerSlots(sampler);slots[1]=null;
            assertArrayEquals(rawSamplerOracle(sampler,0),samplerSeal(sampler).bytes());
            slots[2]=null;assertArrayEquals(rawSamplerOracle(sampler,0),samplerSeal(sampler).bytes());
        }
    }
    @Test void samplerAllEightScalarsAndDerivedOctaveValuesRetainRawBits() throws Exception {
        try(var f=EndFixture.load()) {
            var sampler=baseSampler(f);
            for(String name:java.util.List.of("xzScale","yScale","xzFactor","yFactor","smearScaleMultiplier","scaledXzScale","scaledYScale","maxValue")) {
                var field=nativeField(sampler,name);double original=field.getDouble(sampler);byte[] before=samplerSeal(sampler).bytes();
                try { field.setDouble(sampler,-0.0d);assertFalse(java.util.Arrays.equals(before,samplerSeal(sampler).bytes()));
                    assertArrayEquals(rawSamplerOracle(sampler,0),samplerSeal(sampler).bytes()); }
                finally { field.setDouble(sampler,original); }
            }
            var octave=nativeField(sampler,"upperInterpolatedNoise").get(sampler);
            for(String name:java.util.List.of("persistence","lacunarity","maxValue")) {
                var field=nativeField(octave,name);double original=field.getDouble(octave);
                try { field.setDouble(octave,-0.0d);assertArrayEquals(rawSamplerOracle(sampler,0),samplerSeal(sampler).bytes()); }
                finally { field.setDouble(octave,original); }
            }
        }
    }
    @Test void samplerRejectsNonfiniteDerivedScalarAndOctaveAmplitudeCap() throws Exception {
        samplerRejects(s->nativeField(s,"scaledXzScale").setDouble(s,Double.NaN),"NATIVE_SAMPLER_NONFINITE");
        samplerRejects(s->{var o=nativeField(s,"lowerInterpolatedNoise").get(s);nativeField(o,"amplitudes").set(o,new it.unimi.dsi.fastutil.doubles.DoubleArrayList(new double[65]));},"BUDGET_NATIVE_OCTAVES");
    }
    @Test void sampler64SlotsAreCapturedButDifferingShapeCannotReplay() throws Exception {
        try(var f=EndFixture.load()) {
            var s=baseSampler(f);var o=nativeField(s,"lowerInterpolatedNoise").get(s);
            nativeField(o,"octaveSamplers").set(o,java.util.Arrays.copyOf(lowerSlots(s),64));
            assertArrayEquals(rawSamplerOracle(s,0),samplerSeal(s).bytes());
            rejects("NATIVE_SAMPLER_REBUILD_MISMATCH",()->new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources()).capture(END_BASE,s));
        }
    }
    @Test void samplerRejectsThreeChildAliasAndOrderSwap() throws Exception {
        samplerRejects(s->nativeField(s,"upperInterpolatedNoise").set(s,nativeField(s,"lowerInterpolatedNoise").get(s)),"NATIVE_SAMPLER_ALIASED");
        samplerRejects(s->{var lower=nativeField(s,"lowerInterpolatedNoise");var upper=nativeField(s,"upperInterpolatedNoise");Object old=lower.get(s);lower.set(s,upper.get(s));upper.set(s,old);},"NATIVE_SAMPLER_REBUILD_MISMATCH");
    }
    private static net.minecraft.resource.ResourceManager onSecondBaseRead(EndFixture f,org.junit.jupiter.api.function.Executable mutation) {
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        return (net.minecraft.resource.ResourceManager)java.lang.reflect.Proxy.newProxyInstance(Minecraft121SettingsCanonicalizerTest.class.getClassLoader(),
                new Class<?>[]{net.minecraft.resource.ResourceManager.class},(proxy,method,args)->{
                    if(method.getName().equals("getResource") && calls.incrementAndGet()==2)mutation.execute();
                    return method.invoke(f.resources(),args);
                });
    }
    @Test void samplerNonFirstSlotSameRawNewIdentityIsRejectedAtTerminalRead() throws Exception {
        try(var f=EndFixture.load()) {
            var sampler=baseSampler(f);var slots=lowerSlots(sampler);var codec=net.minecraft.util.math.noise.InterpolatedNoiseSampler.CODEC.codec().codec();
            var rebuilt=codec.parse(NbtOps.INSTANCE,codec.encodeStart(NbtOps.INSTANCE,sampler).getOrThrow()).getOrThrow();
            Object original=slots[1];var replacement=lowerSlots(rebuilt)[1];assertNotSame(original,replacement);
            var before=samplerSeal(sampler);
            var resources=onSecondBaseRead(f,()->{slots[1]=replacement;assertArrayEquals(before.bytes(),samplerSeal(sampler).bytes());assertFalse(before.sameIdentity(samplerSeal(sampler)));});
            var g=graph();rejects("NATIVE_SAMPLER_ORIGINAL_IDENTITY_CHANGED",()->new Minecraft121NativeValueContracts(g,f.registries(),resources).capture(END_BASE,sampler));rejects("GRAPH_FAILED",g::finish);
        }
    }
    @Test void samplerPermutationArraySameBytesIdentityDriftIsRejected() throws Exception {
        try(var f=EndFixture.load()) {
            var s=baseSampler(f);var p=lowerSlots(s)[2];var field=nativeField(p,"permutation");byte[] original=(byte[])field.get(p);
            var resources=onSecondBaseRead(f,()->field.set(p,original.clone()));
            rejects("NATIVE_SAMPLER_ORIGINAL_IDENTITY_CHANGED",()->new Minecraft121NativeValueContracts(graph(),f.registries(),resources).capture(END_BASE,s));
        }
    }
    @Test void samplerTerminalStateMutationCannotHideBehindMatchingCodec() throws Exception {
        try(var f=EndFixture.load()) {
            var s=baseSampler(f);var p=lowerSlots(s)[2];byte[] permutation=(byte[])nativeField(p,"permutation").get(p);
            var resources=onSecondBaseRead(f,()->permutation[255]^=1);
            rejects("NATIVE_SAMPLER_ORIGINAL_STATE_CHANGED",()->new Minecraft121NativeValueContracts(graph(),f.registries(),resources).capture(END_BASE,s));
        }
    }
    @Test @SuppressWarnings("unchecked") void samplerTerminalRegistryEntryIdentityMustRemainExact() throws Exception {
        try(var f=EndFixture.load();var foreign=EndFixture.load()) {
            var registry=f.registries().get(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION);var sampler=baseSampler(f);
            var original=registry.getEntry(END_BASE).orElseThrow();
            var replacement=foreign.registries().get(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION).getEntry(END_BASE).orElseThrow();
            nativeField(replacement,"value").set(replacement,sampler);
            var entries=(java.util.Map<Object,Object>)nativeField(registry,"keyToEntry").get(registry);
            var resources=onSecondBaseRead(f,()->entries.put(END_BASE,replacement));
            try { rejects("NATIVE_SAMPLER_ORIGINAL_IDENTITY_CHANGED",()->new Minecraft121NativeValueContracts(graph(),f.registries(),resources).capture(END_BASE,sampler)); }
            finally { entries.put(END_BASE,original); }
        }
    }
    @Test void samplerForeignSubclassAndNonBaseOwnerReject() throws Exception {
        try(var f=EndFixture.load();var foreign=EndFixture.load()) {
            rejects("NATIVE_DEFINITION_OWNER",()->new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources()).capture(END_BASE,baseSampler(foreign)));
            var subclass=new net.minecraft.util.math.noise.InterpolatedNoiseSampler(new net.minecraft.util.math.random.CheckedRandom(0),0.25,0.25,80,160,4){};
            var entry=f.registries().get(net.minecraft.registry.RegistryKeys.DENSITY_FUNCTION).getEntry(END_BASE).orElseThrow();var field=nativeField(entry,"value");var original=entry.value();
            try { field.set(entry,subclass);rejects("NATIVE_DEFINITION_OWNER",()->new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources()).capture(END_BASE,subclass)); }
            finally { field.set(entry,original); }
            rejects("NATIVE_DEFINITION_OWNER",()->new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources()).capture(END_SETTINGS,original));
        }
    }
    @Test void samplerRepeatedCaptureChargesRawAndCanonicalBudget() {
        try(var f=EndFixture.load()) {
            var s=baseSampler(f);int stateSize=samplerSeal(s).bytes().length;
            var raw=limited(100,100,100,100,8388608,4L*stateSize+314,268435456,128);
            var values=new Minecraft121NativeValueContracts(raw,f.registries(),f.resources());values.capture(END_BASE,s);
            rejects("BUDGET_TOTAL_RAW",()->values.capture(END_BASE,s));rejects("GRAPH_FAILED",raw::finish);
            var canonical=limited(100,100,100,100,8388608,134217728,4L*stateSize+1000,128);
            var second=new Minecraft121NativeValueContracts(canonical,f.registries(),f.resources());second.capture(END_BASE,s);
            rejects("BUDGET_CANONICAL",()->second.capture(END_BASE,s));rejects("GRAPH_FAILED",canonical::finish);
        }
    }
    @Test void samplerCancellationRejectsWithoutClearingInterrupt() {
        try(var f=EndFixture.load()) {
            Thread.currentThread().interrupt();
            try { rejects("NATIVE_SAMPLER_CANCELLED",()->new Minecraft121NativeValueContracts(graph(),f.registries(),f.resources()).capture(END_BASE,baseSampler(f)));assertTrue(Thread.currentThread().isInterrupted()); }
            finally { Thread.interrupted(); }
        }
    }

    private static net.minecraft.registry.RegistryKey<net.minecraft.structure.pool.StructurePool> poolKey(String id) {
        return net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.TEMPLATE_POOL,net.minecraft.util.Identifier.of(id));
    }
    private static net.minecraft.registry.RegistryKey<net.minecraft.structure.processor.StructureProcessorList> processorKey(String id) {
        return net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.PROCESSOR_LIST,net.minecraft.util.Identifier.of(id));
    }
    private static net.minecraft.registry.DynamicRegistryManager processorRegistries(String id,
            net.minecraft.structure.processor.StructureProcessorList value) {
        var processors=new net.minecraft.registry.SimpleRegistry<>(net.minecraft.registry.RegistryKeys.PROCESSOR_LIST,
                com.mojang.serialization.Lifecycle.stable());
        processors.add(processorKey(id),value,net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);
        processors.freeze();
        return new net.minecraft.registry.DynamicRegistryManager.ImmutableImpl(java.util.List.of(processors));
    }
    @Test void namedProcessorListRequiresAdmittedNativeDefinition() {
        var value=new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of(
                net.minecraft.structure.processor.NopStructureProcessor.INSTANCE));
        var registries=processorRegistries("test:nop",value);
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(
                net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            var g=graph();var closure=new Minecraft121RegistryClosure(g,registries,resources);
            closure.reference(ROOT,"processor",processorKey("test:nop"));closure.drain();
            assertTrue(g.finish().length>0);
        } finally {resources.close();}
    }
    private static byte[] namedProcessorBytes(String id,net.minecraft.structure.processor.StructureProcessorList value) {
        var registries=processorRegistries(id,value);
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(
                net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            var g=graph();var closure=new Minecraft121RegistryClosure(g,registries,resources);
            closure.reference(ROOT,"processor",processorKey(id));closure.drain();return g.finish();
        } finally {resources.close();}
    }
    @Test void namedProcessorCanonicalBytesPreserveEmptyTypeAndOrder() {
        var nop=net.minecraft.structure.processor.NopStructureProcessor.INSTANCE;
        var lava=net.minecraft.structure.processor.LavaSubmergedBlockStructureProcessor.INSTANCE;
        var empty=namedProcessorBytes("test:list",new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of()));
        var one=namedProcessorBytes("test:list",new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of(nop)));
        var other=namedProcessorBytes("test:list",new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of(lava)));
        var forward=namedProcessorBytes("test:list",new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of(nop,lava)));
        var reverse=namedProcessorBytes("test:list",new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of(lava,nop)));
        assertFalse(Arrays.equals(empty,one));assertFalse(Arrays.equals(one,other));assertFalse(Arrays.equals(forward,reverse));
        String text=new String(forward,java.nio.charset.StandardCharsets.ISO_8859_1);
        assertTrue(text.contains("minecraft:nop"));assertTrue(text.contains("minecraft:lava_submerged_block"));
    }
    @Test void namedProcessorCaptureOwnsEarlierGraphAfterSourceMutation() {
        var mutable=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>();
        mutable.add(net.minecraft.structure.processor.NopStructureProcessor.INSTANCE);
        var registries=processorRegistries("test:mutable",new net.minecraft.structure.processor.StructureProcessorList(mutable));
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(
                net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            // finish結果會快取：先drain、再改來源，最後才第一次finish，舊圖若仍讀可變來源才會被抓到。
            var old=graph();var a=new Minecraft121RegistryClosure(old,registries,resources);
            a.reference(ROOT,"processor",processorKey("test:mutable"));a.drain();
            mutable.set(0,net.minecraft.structure.processor.LavaSubmergedBlockStructureProcessor.INSTANCE);
            assertArrayEquals(namedProcessorBytes("test:mutable",new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of(
                    net.minecraft.structure.processor.NopStructureProcessor.INSTANCE))),old.finish(),"drain時的[NOP]須已由舊圖擁有");
            var fresh=graph();var b=new Minecraft121RegistryClosure(fresh,registries,resources);
            b.reference(ROOT,"processor",processorKey("test:mutable"));b.drain();
            assertArrayEquals(namedProcessorBytes("test:mutable",new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of(
                    net.minecraft.structure.processor.LavaSubmergedBlockStructureProcessor.INSTANCE))),fresh.finish(),"新capture須反映新值");
        } finally {resources.close();}
    }
    @Test void namedProcessorRejectsUnsupportedNativeAndForeignTypes() {
        var unsupported=new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of(
                new net.minecraft.structure.processor.BlockIgnoreStructureProcessor(java.util.List.of())));
        var subclass=new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of()) {};
        var lavaSubclass=new net.minecraft.structure.processor.LavaSubmergedBlockStructureProcessor() {};
        var cases=java.util.List.of(unsupported,subclass,
                new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of(lavaSubclass)));
        var codes=java.util.List.of("UNSUPPORTED_PROCESSOR_TYPE","NATIVE_DEFINITION_OWNER","NATIVE_DEFINITION_SOURCE");
        for(int i=0;i<cases.size();i++) {
            var registries=processorRegistries("test:bad",cases.get(i));
            var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(
                    net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
            try {
                var g=graph();var c=new Minecraft121RegistryClosure(g,registries,resources);
                c.reference(ROOT,"processor",processorKey("test:bad"));
                rejects(codes.get(i),c::drain);rejects("GRAPH_FAILED",g::finish);
            } finally {resources.close();}
        }
    }
    @Test void namedProcessorChecksEveryElementNotOnlyTheFirst() {
        var trailingNull=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>();
        trailingNull.add(net.minecraft.structure.processor.LavaSubmergedBlockStructureProcessor.INSTANCE);trailingNull.add(null);
        // 兩案都由require拒絕，不帶cause。
        assertAll(
                ()->processorRejects("UNSUPPORTED_PROCESSOR_TYPE","subcase=UNSUPPORTED_PROCESSOR_TYPE（第二項為BlockIgnore）",
                        java.util.List.of(net.minecraft.structure.processor.NopStructureProcessor.INSTANCE,
                                new net.minecraft.structure.processor.BlockIgnoreStructureProcessor(java.util.List.of())),null),
                ()->processorRejects("PROCESSOR_LIST_CHANGED","subcase=PROCESSOR_LIST_CHANGED（尾端null）",trailingNull,null));
    }
    /** Q2用：ROOT payload與reference都在呼叫端的rejects之外完成，回傳尚未drain的closure。 */
    private static Minecraft121RegistryClosure processorPayloadClosure(Minecraft121SettingsGraph g,int count,
            net.minecraft.resource.ResourceManager resources) {
        var nop=(net.minecraft.structure.processor.StructureProcessor)net.minecraft.structure.processor.NopStructureProcessor.INSTANCE;
        g.payload(ROOT,NbtInt.of(1));
        var c=new Minecraft121RegistryClosure(g,processorRegistries("test:payload",
                new net.minecraft.structure.processor.StructureProcessorList(java.util.Collections.nCopies(count,nop))),resources);
        c.reference(ROOT,"processor",processorKey("test:payload"));
        return c;
    }
    @Test void namedProcessorPayloadIsBoundedByGraphCanonicalBudgetDuringDrain() {
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(
                net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            // 同一組limits：ROOT、reference與1項payload都放得下，4096項payload放不下；拒絕只能發生在drain內的processor payload。
            assertAll(
                    ()->assertAll("subcase=count=1",()->{
                        var g=limited(10,10,10,10,100,134217728,2048,128);var c=processorPayloadClosure(g,1,resources);
                        c.drain();assertTrue(g.finish().length>0,"小payload在同一組limits下須可完成");}),
                    ()->assertAll("subcase=count=4096",()->{
                        var g=limited(10,10,10,10,100,134217728,2048,128);var c=processorPayloadClosure(g,4096,resources);
                        rejects("BUDGET_CANONICAL",c::drain);rejects("GRAPH_FAILED",g::finish);}));
        } finally {resources.close();}
    }
    @Test void namedProcessorCountCapIsIndependentOfGraphBudget() {
        var nop=net.minecraft.structure.processor.NopStructureProcessor.INSTANCE;
        var atCap=java.util.Collections.nCopies(4096,(net.minecraft.structure.processor.StructureProcessor)nop);
        assertTrue(namedProcessorBytes("test:large",new net.minecraft.structure.processor.StructureProcessorList(atCap)).length>0);
        var tooLarge=processorRegistries("test:large",new net.minecraft.structure.processor.StructureProcessorList(
                java.util.Collections.nCopies(4097,(net.minecraft.structure.processor.StructureProcessor)nop)));
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(
                net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            var g=graph();var c=new Minecraft121RegistryClosure(g,tooLarge,resources);
            c.reference(ROOT,"processor",processorKey("test:large"));
            rejects("BUDGET_PROCESSORS",c::drain);rejects("GRAPH_FAILED",g::finish);
        } finally {resources.close();}
    }
    @Test void namedProcessorMissingTargetWrongRegistryAndInlineFailClosed() {
        var processors=new net.minecraft.registry.SimpleRegistry<>(net.minecraft.registry.RegistryKeys.PROCESSOR_LIST,
                com.mojang.serialization.Lifecycle.stable());processors.freeze();
        var noise=noiseRegistry();
        var registries=new net.minecraft.registry.DynamicRegistryManager.ImmutableImpl(java.util.List.of(processors,noise));
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(
                net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            for(int i=0;i<3;i++) {
                var g=graph();var c=new Minecraft121RegistryClosure(g,registries,resources);final int variant=i;
                rejects(i==0?"REQUIRED_REGISTRY_TARGET_MISSING":i==1?"REQUIRED_REGISTRY_MISSING":"UNSUPPORTED_INLINE_ENTRY",()->{
                    if(variant==0)c.reference(ROOT,"missing",processorKey("test:missing"));
                    else if(variant==1)c.reference(ROOT,"wrong",poolKey("test:missing"));
                    else c.entry(ROOT,"inline",net.minecraft.registry.entry.RegistryEntry.of(
                            new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of())));
                    c.drain();
                });rejects("GRAPH_FAILED",g::finish);
            }
        } finally {resources.close();}
    }
    @Test void namedProcessorNullAndChangingListFailClosed() {
        var nullItem=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>();nullItem.add(null);
        var drifting=new java.util.AbstractList<net.minecraft.structure.processor.StructureProcessor>() {
            int reads;
            @Override public int size(){return ++reads==1?1:2;}
            @Override public net.minecraft.structure.processor.StructureProcessor get(int index){return net.minecraft.structure.processor.NopStructureProcessor.INSTANCE;}
        };
        var cases=java.util.List.of(nullItem,drifting);
        for(int i=0;i<cases.size();i++) {
            var registries=processorRegistries("test:bad",new net.minecraft.structure.processor.StructureProcessorList(cases.get(i)));
            var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(
                    net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
            try {
                var g=graph();var c=new Minecraft121RegistryClosure(g,registries,resources);
                c.reference(ROOT,"processor",processorKey("test:bad"));
                rejects("PROCESSOR_LIST_CHANGED",c::drain);rejects("GRAPH_FAILED",g::finish);
            } finally {resources.close();}
        }
    }
    /**
     * 期望drain以code拒絕並毒化Graph。expectedCause為null時斷言沒有cause（require路徑），
     * 否則斷言cause為該型別；回傳Failure供呼叫端再驗。reference在assertThrows之外，失敗即為ERROR。
     */
    private static Minecraft121SettingsGraph.Failure processorRejects(String code,String label,
            java.util.List<net.minecraft.structure.processor.StructureProcessor> list,Class<? extends Throwable> expectedCause) {
        var registries=processorRegistries("test:bad",new net.minecraft.structure.processor.StructureProcessorList(list));
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(
                net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            var g=graph();var c=new Minecraft121RegistryClosure(g,registries,resources);
            c.reference(ROOT,"processor",processorKey("test:bad"));
            var failure=assertThrows(Minecraft121SettingsGraph.Failure.class,c::drain,label);
            assertEquals(code,failure.getMessage(),label);
            if(expectedCause==null)assertNull(failure.getCause(),label+"：require路徑不得帶cause");
            else assertInstanceOf(expectedCause,failure.getCause(),label+"：須保留原因例外");
            assertEquals("GRAPH_FAILED",assertThrows(Minecraft121SettingsGraph.Failure.class,g::finish,label).getMessage(),label);
            return failure;
        } finally {resources.close();}
    }
    @Test void namedProcessorListUnreadableOrDriftingSourceFailsAsChanged() {
        var nop=(net.minecraft.structure.processor.StructureProcessor)net.minecraft.structure.processor.NopStructureProcessor.INSTANCE;
        var sizeFails=new java.util.AbstractList<net.minecraft.structure.processor.StructureProcessor>() {
            @Override public int size(){throw new UnsupportedOperationException("fixture size");}
            @Override public net.minecraft.structure.processor.StructureProcessor get(int index){return nop;}
        };
        var shorter=new java.util.AbstractList<net.minecraft.structure.processor.StructureProcessor>() {
            int reads;
            @Override public int size(){return ++reads==1?2:1;}
            @Override public net.minecraft.structure.processor.StructureProcessor get(int index){return nop;}
        };
        var structural=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>() {
            boolean added;
            @Override public java.util.Iterator<net.minecraft.structure.processor.StructureProcessor> iterator() {
                var delegate=super.iterator();
                return new java.util.Iterator<>() {
                    @Override public boolean hasNext(){return delegate.hasNext();}
                    @Override public net.minecraft.structure.processor.StructureProcessor next(){
                        var item=delegate.next();if(!added){added=true;add(nop);}return item;
                    }
                };
            }
        };
        structural.add(nop);structural.add(nop);
        // production依序讀size：配置前、第一遍後、第二遍後；ArrayList自身iterator不呼叫size()。
        var grownAfterCopy=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>() {
            int reads;
            @Override public int size(){return ++reads==2?3:super.size();}
        };
        grownAfterCopy.add(nop);grownAfterCopy.add(nop);
        var grownAfterVerify=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>() {
            int reads;
            @Override public int size(){return ++reads==3?3:super.size();}
        };
        grownAfterVerify.add(nop);grownAfterVerify.add(nop);
        var verifyShorter=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>() {
            int iterators;
            @Override public java.util.Iterator<net.minecraft.structure.processor.StructureProcessor> iterator() {
                return ++iterators==1?super.iterator():java.util.List.of(nop).iterator();
            }
        };
        verifyShorter.add(nop);verifyShorter.add(nop);
        var verifyLonger=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>() {
            int iterators;
            @Override public java.util.Iterator<net.minecraft.structure.processor.StructureProcessor> iterator() {
                return ++iterators==1?super.iterator():java.util.List.of(nop,nop,nop).iterator();
            }
        };
        verifyLonger.add(nop);verifyLonger.add(nop);
        assertAll(
                ()->processorRejects("PROCESSOR_LIST_CHANGED","getList()==null",null,null),
                ()->processorRejects("PROCESSOR_LIST_CHANGED","size()丟例外",sizeFails,UnsupportedOperationException.class),
                ()->processorRejects("PROCESSOR_LIST_CHANGED","清單比size短",shorter,null),
                ()->processorRejects("PROCESSOR_LIST_CHANGED","迭代中結構性add（CME）",structural,java.util.ConcurrentModificationException.class),
                ()->processorRejects("PROCESSOR_LIST_CHANGED","第一遍後size改變",grownAfterCopy,null),
                ()->processorRejects("PROCESSOR_LIST_CHANGED","第二遍較短",verifyShorter,null),
                ()->processorRejects("PROCESSOR_LIST_CHANGED","第二遍較長",verifyLonger,null),
                ()->processorRejects("PROCESSOR_LIST_CHANGED","第二遍後size改變",grownAfterVerify,null));
    }
    @Test void namedProcessorListNegativeSizeAndExhaustedIteratorFailAsChanged() {
        var nop=(net.minecraft.structure.processor.StructureProcessor)net.minecraft.structure.processor.NopStructureProcessor.INSTANCE;
        var negative=new java.util.AbstractList<net.minecraft.structure.processor.StructureProcessor>() {
            @Override public int size(){return -1;}
            @Override public net.minecraft.structure.processor.StructureProcessor get(int index){return nop;}
        };
        // AbstractList的iterator在get丟IndexOutOfBounds且modCount未變時改丟NoSuchElementException（清單在hasNext後縮短）。
        var exhausted=new java.util.AbstractList<net.minecraft.structure.processor.StructureProcessor>() {
            @Override public int size(){return 1;}
            @Override public net.minecraft.structure.processor.StructureProcessor get(int index){throw new IndexOutOfBoundsException(index);}
        };
        assertAll(
                ()->processorRejects("PROCESSOR_LIST_CHANGED","size()為負",negative,null),
                ()->processorRejects("PROCESSOR_LIST_CHANGED","iterator提早耗盡（NoSuchElementException）",exhausted,
                        java.util.NoSuchElementException.class));
    }
    @Test void namedProcessorListLaterReadFailuresNormalizeWithCause() {
        var nop=(net.minecraft.structure.processor.StructureProcessor)net.minecraft.structure.processor.NopStructureProcessor.INSTANCE;
        // production依序讀size：配置前、第一遍後、第二遍後；iterator()：第一遍、第二遍。以下三點都在第一次size()之後。
        var secondSizeFails=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>() {
            int reads;
            @Override public int size(){if(++reads==2)throw new UnsupportedOperationException("fixture second size");return super.size();}
        };
        secondSizeFails.add(nop);secondSizeFails.add(nop);
        // IllegalStateException是Failure的父類：須被正規化，不可被當成已編碼的Failure原樣交回。
        var secondIteratorFails=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>() {
            int iterators;
            @Override public java.util.Iterator<net.minecraft.structure.processor.StructureProcessor> iterator() {
                if(++iterators==2)throw new IllegalStateException("fixture second iterator");
                return super.iterator();
            }
        };
        secondIteratorFails.add(nop);secondIteratorFails.add(nop);
        var hasNextFails=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>() {
            @Override public java.util.Iterator<net.minecraft.structure.processor.StructureProcessor> iterator() {
                return new java.util.Iterator<>() {
                    @Override public boolean hasNext(){throw new UnsupportedOperationException("fixture hasNext");}
                    @Override public net.minecraft.structure.processor.StructureProcessor next(){throw new AssertionError("hasNext已丟例外，不應呼叫next");}
                };
            }
        };
        hasNextFails.add(nop);
        assertAll(
                ()->assertEquals("fixture second size",processorRejects("PROCESSOR_LIST_CHANGED","第二次size()丟UOE",
                        secondSizeFails,UnsupportedOperationException.class).getCause().getMessage(),"第二次size()：cause須為fixture例外"),
                ()->assertEquals("fixture second iterator",processorRejects("PROCESSOR_LIST_CHANGED","第二次iterator()丟ISE",
                        secondIteratorFails,IllegalStateException.class).getCause().getMessage(),"第二次iterator()：cause須為fixture例外"),
                ()->assertEquals("fixture hasNext",processorRejects("PROCESSOR_LIST_CHANGED","第一遍hasNext()丟UOE",
                        hasNextFails,UnsupportedOperationException.class).getCause().getMessage(),"hasNext()：cause須為fixture例外"));
    }
    @Test void namedProcessorSameSizeReplacementDuringCopyFailsClosed() {
        var changing=new java.util.ArrayList<net.minecraft.structure.processor.StructureProcessor>() {
            boolean changed;
            @Override public java.util.Iterator<net.minecraft.structure.processor.StructureProcessor> iterator() {
                var delegate=super.iterator();
                return new java.util.Iterator<>() {
                    @Override public boolean hasNext(){return delegate.hasNext();}
                    @Override public net.minecraft.structure.processor.StructureProcessor next(){
                        var item=delegate.next();
                        if(!changed){changed=true;set(0,net.minecraft.structure.processor.LavaSubmergedBlockStructureProcessor.INSTANCE);
                            set(1,net.minecraft.structure.processor.LavaSubmergedBlockStructureProcessor.INSTANCE);}
                        return item;
                    }
                };
            }
        };
        changing.add(net.minecraft.structure.processor.NopStructureProcessor.INSTANCE);
        changing.add(net.minecraft.structure.processor.NopStructureProcessor.INSTANCE);
        var registries=processorRegistries("test:changing",new net.minecraft.structure.processor.StructureProcessorList(changing));
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            var g=graph();var c=new Minecraft121RegistryClosure(g,registries,resources);
            c.reference(ROOT,"processor",processorKey("test:changing"));
            rejects("PROCESSOR_LIST_CHANGED",c::drain);rejects("GRAPH_FAILED",g::finish);
        } finally {resources.close();}
    }
    @Test void namedProcessorDoesNotUseSameIdFromWrongRegistry() {
        var processors=new net.minecraft.registry.SimpleRegistry<>(net.minecraft.registry.RegistryKeys.PROCESSOR_LIST,
                com.mojang.serialization.Lifecycle.stable());processors.freeze();
        var noise=noiseRegistry();assertTrue(noise.getEntry(noiseKey("a")).isPresent());
        var registries=new net.minecraft.registry.DynamicRegistryManager.ImmutableImpl(java.util.List.of(processors,noise));
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            var g=graph();var c=new Minecraft121RegistryClosure(g,registries,resources);
            rejects("REQUIRED_REGISTRY_TARGET_MISSING",()->{c.reference(ROOT,"wrong",processorKey("minecraft:a"));c.drain();});
            rejects("GRAPH_FAILED",g::finish);
        } finally {resources.close();}
    }
    private static String encodedGraphFields(String... fields) throws java.io.IOException {
        var bytes=new java.io.ByteArrayOutputStream();var output=new java.io.DataOutputStream(bytes);
        for(var field:fields){byte[] value=field.getBytes(java.nio.charset.StandardCharsets.UTF_8);output.writeInt(value.length);output.write(value);}
        return bytes.toString(java.nio.charset.StandardCharsets.ISO_8859_1);
    }
    @Test void namedProcessorKeepsBothAliasScopedUses(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        try(var f=new PoolFixture(root,"test:processors",java.util.List.of(net.minecraft.structure.processor.NopStructureProcessor.INSTANCE),"test:shared")) {
            var g=graph();var c=new Minecraft121RegistryClosure(g,f.context);
            var binding=net.minecraft.structure.pool.alias.StructurePoolAliasBinding.direct(poolKey("test:symbol"),poolKey("test:pool"));
            c.alias(ROOT,"alias-one",binding);c.alias(ROOT,"alias-two",binding);c.drain();
            String encoded=new String(g.finish(),java.nio.charset.StandardCharsets.ISO_8859_1);
            for(var path:java.util.List.of("alias-one","alias-two")) {
                String scope=ROOT.kind()+"/"+ROOT.registry()+"/"+ROOT.id()+"/"+path;
                assertTrue(encoded.contains(encodedGraphFields("REGISTRY",net.minecraft.registry.RegistryKeys.PROCESSOR_LIST.getValue().toString(),
                        "test:processors",scope,"required-processors")),path);
            }
        }
    }
    @Test void namedProcessorRepeatedUsesKeepBothEdgesAndBudget() {
        var registries=processorRegistries("test:same",new net.minecraft.structure.processor.StructureProcessorList(
                java.util.List.of(net.minecraft.structure.processor.NopStructureProcessor.INSTANCE)));
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(
                net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            var g=graph();var c=new Minecraft121RegistryClosure(g,registries,resources);
            c.reference(ROOT,"first",processorKey("test:same"));c.reference(ROOT,"second",processorKey("test:same"));c.drain();
            String text=new String(g.finish(),java.nio.charset.StandardCharsets.ISO_8859_1);
            assertTrue(text.contains("first"));assertTrue(text.contains("second"));
            var limited=limited(10,1,10,10,8388608,134217728,268435456,128);
            limited.payload(ROOT,NbtInt.of(1));var d=new Minecraft121RegistryClosure(limited,registries,resources);
            d.reference(ROOT,"first",processorKey("test:same"));
            rejects("BUDGET_EDGES",()->d.reference(ROOT,"second",processorKey("test:same")));
            rejects("GRAPH_FAILED",limited::finish);
        } finally {resources.close();}
    }
    private static net.minecraft.structure.pool.SinglePoolElement single(String id) {
        return net.minecraft.structure.pool.StructurePoolElement.ofSingle(id).apply(net.minecraft.structure.pool.StructurePool.Projection.RIGID);
    }
    private static final class PoolFixture implements AutoCloseable {
        final net.minecraft.resource.LifecycledResourceManagerImpl rm=new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        final net.minecraft.world.level.storage.LevelStorage.Session session;
        final net.minecraft.registry.DynamicRegistryManager registries;
        final ServerSettingsContext context;
        PoolFixture(java.nio.file.Path root,net.minecraft.structure.pool.StructurePoolElement... elements) throws Exception {
            this(root,null,null,null,elements);
        }
        PoolFixture(java.nio.file.Path root,String processorId,java.util.List<net.minecraft.structure.processor.StructureProcessor> values,
                String template,net.minecraft.structure.pool.StructurePoolElement... elements) throws Exception {
            java.nio.file.Files.createDirectories(root);session=net.minecraft.world.level.storage.LevelStorage.create(root).createSession("pool");
            var processors=new net.minecraft.registry.SimpleRegistry<>(net.minecraft.registry.RegistryKeys.PROCESSOR_LIST,com.mojang.serialization.Lifecycle.stable());
            if(processorId!=null)processors.add(processorKey(processorId),new net.minecraft.structure.processor.StructureProcessorList(values),
                    net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);
            processors.freeze();
            var pools=new net.minecraft.registry.SimpleRegistry<>(net.minecraft.registry.RegistryKeys.TEMPLATE_POOL,com.mojang.serialization.Lifecycle.stable());
            var fallback=pools.createMutableEntryLookup().getOrThrow(poolKey("test:pool"));
            var weighted=new java.util.ArrayList<com.mojang.datafixers.util.Pair<net.minecraft.structure.pool.StructurePoolElement,Integer>>();
            for(var e:elements)weighted.add(com.mojang.datafixers.util.Pair.of(e,1));
            if(template!=null)weighted.add(com.mojang.datafixers.util.Pair.of(net.minecraft.structure.pool.StructurePoolElement.ofProcessedSingle(
                    template,processors.getEntry(processorKey(processorId)).orElseThrow()).apply(
                    net.minecraft.structure.pool.StructurePool.Projection.RIGID),1));
            pools.add(poolKey("test:pool"),new net.minecraft.structure.pool.StructurePool(fallback,weighted),net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);pools.freeze();
            // 全域static registry只讀放入：BLOCK、ITEM，以及ITEM leaf的component codec要求的DATA_COMPONENT_TYPE、ATTRIBUTE、STATUS_EFFECT
            // （D1b-3a的固定identity聯集）。模板BE內的item引用由ITEM leaf擷取（缺ITEM時closure會在REQUIRED_REGISTRY_MISSING就停下）。
            registries=withItemLeafRegistries(pools,processors);
            var lookup=net.minecraft.registry.Registries.BLOCK.getReadOnlyWrapper().withFeatureFilter(net.minecraft.resource.featuretoggle.FeatureFlags.DEFAULT_ENABLED_FEATURES);
            var manager=new net.minecraft.structure.StructureTemplateManager(rm,session,net.minecraft.datafixer.Schemas.getFixer(),lookup);
            var contexts=new Minecraft121SettingsContexts(this);contexts.publishInitial(new Minecraft121SettingsContexts.Sources(registries,rm,manager,session,true));context=contexts.acquire(this);
        }
        void present(String id) throws Exception {
            NbtIo.writeCompressed(new net.minecraft.structure.StructureTemplate().writeNbt(new NbtCompound()),savedTemplate(id));
        }
        /** 從classpath的固定1.21 JAR複製vanilla模板原始bytes到saved路徑（不改寫內容）；回傳解出的原始NBT供fixture前提與暖機使用。 */
        NbtCompound presentVanilla(String id) throws Exception {
            var key=net.minecraft.util.Identifier.of(id);byte[] bytes;
            try(var in=Minecraft121SettingsCanonicalizerTest.class.getResourceAsStream("/data/"+key.getNamespace()+"/structure/"+key.getPath()+".nbt")) {
                assertNotNull(in,"fixture前提：classpath須有vanilla模板 "+id);bytes=in.readAllBytes();
            }
            java.nio.file.Files.write(savedTemplate(id),bytes);
            return NbtIo.readCompressed(new java.io.ByteArrayInputStream(bytes),NbtSizeTracker.ofUnlimitedBytes());
        }
        /** 把合成或改過的模板NBT寫到saved路徑（覆寫）；capture每次都重讀來源並隔離重建，不經manager快取。 */
        void presentNbt(String id,NbtCompound template) throws Exception {
            NbtIo.writeCompressed(template,savedTemplate(id));
        }
        private java.nio.file.Path savedTemplate(String id) throws Exception {
            var key=net.minecraft.util.Identifier.of(id);var path=session.getDirectory(net.minecraft.util.WorldSavePath.GENERATED)
                .resolve(key.getNamespace()+"/structures/"+key.getPath()+".nbt");java.nio.file.Files.createDirectories(path.getParent());
            return path;
        }
        @Override public void close() throws Exception {try{session.close();}finally{rm.close();}}
    }
    @Test void processedSingleKeepsNamedProcessorEdgeDistinctFromInlineEmpty(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        for(var values:java.util.List.of(java.util.List.<net.minecraft.structure.processor.StructureProcessor>of(),
                java.util.List.<net.minecraft.structure.processor.StructureProcessor>of(net.minecraft.structure.processor.NopStructureProcessor.INSTANCE),
                java.util.List.<net.minecraft.structure.processor.StructureProcessor>of(net.minecraft.structure.processor.LavaSubmergedBlockStructureProcessor.INSTANCE))) {
            try(var f=new PoolFixture(root.resolve("case-"+values.size()+"-"+(values.isEmpty()?"empty":values.get(0).getClass().getSimpleName())),
                    "test:processors",values,"test:shared")) {
                var g=graph();var c=new Minecraft121RegistryClosure(g,f.context);c.reference(ROOT,"pool",poolKey("test:pool"));c.drain();
                String text=new String(g.finish(),java.nio.charset.StandardCharsets.ISO_8859_1);
                assertTrue(text.contains("test:processors"));assertTrue(text.contains("required-processors"));
                assertTrue(text.contains("test:shared"));
            }
        }
        try(var f=new PoolFixture(root.resolve("inline"),single("test:shared"))) {
            var g=graph();var c=new Minecraft121RegistryClosure(g,f.context);c.reference(ROOT,"pool",poolKey("test:pool"));c.drain();
            assertFalse(new String(g.finish(),java.nio.charset.StandardCharsets.ISO_8859_1).contains("test:processors"));
        }
    }
    @Test void nonEmptyPoolSingleCodecLocationCreatesTemplateEdge(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        try(var f=new PoolFixture(root,single("test:shared"))) {
            var codec=net.minecraft.structure.pool.SinglePoolElement.CODEC.codec();var ops=f.registries.getOps(NbtOps.INSTANCE);
            var encoded=codec.encodeStart(ops,single("test:shared")).getOrThrow();
            assertEquals(encoded,codec.encodeStart(ops,codec.parse(ops,encoded).getOrThrow()).getOrThrow(),"fixture原生Single left必能roundtrip");
            var g=graph();var c=new Minecraft121RegistryClosure(g,f.context);c.reference(ROOT,"pool",poolKey("test:pool"));c.drain();
            String absent=new String(g.finish(),java.nio.charset.StandardCharsets.ISO_8859_1);
            assertTrue(absent.contains("ABSENT_NATIVE_BLANK"));assertTrue(absent.contains("test:shared"));assertTrue(absent.contains("fallback"));
            f.present("test:shared");var h=graph();var d=new Minecraft121RegistryClosure(h,f.context);d.reference(ROOT,"pool",poolKey("test:pool"));d.drain();
            assertTrue(new String(h.finish(),java.nio.charset.StandardCharsets.ISO_8859_1).contains("PRESENT"));assertFalse(Arrays.equals(g.finish(),h.finish()));
        }
    }
    @Test void singleCodecRejectsLegacySubclassAndInlineRight(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        var ctor=net.minecraft.structure.pool.SinglePoolElement.class.getDeclaredConstructors()[0];ctor.setAccessible(true);
        var inline=(net.minecraft.structure.pool.SinglePoolElement)ctor.newInstance(com.mojang.datafixers.util.Either.right(new net.minecraft.structure.StructureTemplate()),
            net.minecraft.registry.entry.RegistryEntry.of(new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of())),
            net.minecraft.structure.pool.StructurePool.Projection.RIGID,java.util.Optional.empty());
        var legacy=net.minecraft.structure.pool.StructurePoolElement.ofLegacySingle("test:shared").apply(net.minecraft.structure.pool.StructurePool.Projection.RIGID);
        var subclass=new net.minecraft.structure.pool.SinglePoolElement(com.mojang.datafixers.util.Either.left(net.minecraft.util.Identifier.of("test:shared")),
            net.minecraft.registry.entry.RegistryEntry.of(new net.minecraft.structure.processor.StructureProcessorList(java.util.List.of())),
            net.minecraft.structure.pool.StructurePool.Projection.RIGID,java.util.Optional.empty()) {};
        var cases=java.util.List.of(legacy,subclass,inline);
        for(int i=0;i<cases.size();i++)try(var f=new PoolFixture(root.resolve("case-"+i),cases.get(i))) {
            var g=graph();var c=new Minecraft121RegistryClosure(g,f.context);c.reference(ROOT,"pool",poolKey("test:pool"));
            rejects(i==2?"UNSUPPORTED_SINGLE_LOCATION":"UNSUPPORTED_POOL_ELEMENT",c::drain);rejects("GRAPH_FAILED",g::finish);
        }
    }
    @Test void sameTemplateDifferentUsesAndAliasOccurrenceExpand(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        try(var f=new PoolFixture(root,single("test:shared"))) {
            var g=graph();var c=new Minecraft121RegistryClosure(g,f.context);
            c.template(ROOT,"one",net.minecraft.util.Identifier.of("test:shared"),Minecraft121TemplateSettingsAdapter.Use.EXACT_SINGLE,"scope-a");
            c.template(ROOT,"two",net.minecraft.util.Identifier.of("test:shared"),Minecraft121TemplateSettingsAdapter.Use.EXACT_SINGLE,"scope-b");c.drain();
            String bytes=new String(g.finish(),java.nio.charset.StandardCharsets.ISO_8859_1);assertTrue(bytes.contains("scope-a"));assertTrue(bytes.contains("scope-b"));
            var h=graph();var d=new Minecraft121RegistryClosure(h,f.context);d.reference(ROOT,"pool",poolKey("test:pool"));
            d.alias(ROOT,"alias",net.minecraft.structure.pool.alias.StructurePoolAliasBinding.direct(poolKey("test:symbol"),poolKey("test:pool")));d.drain();
            assertTrue(new String(h.finish(),java.nio.charset.StandardCharsets.ISO_8859_1).contains("alias-target"));
        }
    }
    @Test void singleThenUnknownAndUnknownThenSingleBothReject(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        for(boolean reverse:java.util.List.of(false,true))try(var f=new PoolFixture(root.resolve("order-"+reverse))) {
            var g=graph();var c=new Minecraft121RegistryClosure(g,f.context);var id=net.minecraft.util.Identifier.of("test:shared");
            rejects("TEMPLATE_ABSENCE_UNSUPPORTED_USE",()->{
                c.template(ROOT,"one",id,reverse?Minecraft121TemplateSettingsAdapter.Use.UNKNOWN:Minecraft121TemplateSettingsAdapter.Use.EXACT_SINGLE,"scope");
                c.template(ROOT,"two",id,reverse?Minecraft121TemplateSettingsAdapter.Use.EXACT_SINGLE:Minecraft121TemplateSettingsAdapter.Use.UNKNOWN,"scope");c.drain();
            });rejects("GRAPH_FAILED",g::finish);
        }
    }
    /** 在任何lease之外先對fixture的同一個pool encode一次，降低pool codec encode路徑的冷成本落在drain lease內的風險（parse等路徑未暖機）。 */
    private static void warmPoolCodec(PoolFixture f) {
        net.minecraft.structure.pool.StructurePool.CODEC.encodeStart(f.registries.getOps(NbtOps.INSTANCE),
                f.registries.get(net.minecraft.registry.RegistryKeys.TEMPLATE_POOL).get(poolKey("test:pool"))).getOrThrow();
    }
    @Test void templateStateEdgeResourceRawCanonicalBudgetOverflowRejected(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        // BUDGET_CANONICAL子案已拆到templateCanonicalBudgetRejectsInsideDrainAtExactBoundary：舊的canonical=128在reference就被拒，從未進drain。
        String[] codes={"BUDGET_EDGES","BUDGET_STATES","BUDGET_RESOURCES","BUDGET_RAW"};
        // 任何lease之前先算blank charge，本方法只拿它暖機：BUDGET_RESOURCES是本方法第一個在lease內capture的子案，先讓JVM首次的原生blank template載入落在lease外。
        // 每個子案也先在lease外對同一個pool encode一次（BUDGET_EDGES是第一個drain的子案），讓pool codec的encode冷成本不落在lease內。
        // 100ms量的是hold，不排除冷類別載入；這些暖機只降低風險，不代表lease內已沒有冷成本，production冷啟動仍屬live hold I-1。
        Minecraft121TemplateValueContracts.measure(new net.minecraft.structure.StructureTemplate().writeNbt(new NbtCompound()),0);
        var checks=new java.util.ArrayList<org.junit.jupiter.api.function.Executable>();
        for(int index=0;index<codes.length;index++){final int i=index;checks.add(()->assertAll("subcase="+codes[i],()->{try(var f=new PoolFixture(root.resolve("budget-"+i),single("test:a"),single("test:b"))) {
            warmPoolCodec(f);
            var g=limited(100,i==0?1:100,i==1?1:100,i==2?1:10,i==3?1:10000,100000,100000,128);
            var c=new Minecraft121RegistryClosure(g,f.context);final String code=codes[i];
            // ROOT payload與reference放在rejects之外：它們若在drain之前就失敗，會成為ERROR，不會被當成預期的拒絕。
            g.payload(ROOT,NbtInt.of(1));c.reference(ROOT,"pool",poolKey("test:pool"));
            rejects(code,c::drain);rejects("GRAPH_FAILED",g::finish);
        }}));}
        assertAll(checks);
    }
    @Test void templateCanonicalBudgetRejectsInsideDrainAtExactBoundary(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        // 暖機同上，只降低風險：任何lease之前先算blank charge，並對同一個pool encode一次。
        Minecraft121TemplateValueContracts.measure(new net.minecraft.structure.StructureTemplate().writeNbt(new NbtCompound()),0);
        try(var f=new PoolFixture(root,single("test:a"),single("test:b"))) {
            warmPoolCodec(f);
            // Graph的canonicalBytes（初值加上每次reserve、payload與reference的累加）恰等於finish輸出長度；此路徑不收nativeState費。
            // 先以標準limits完整drain＋finish量出L；canonical=L須完成且bytes相同，canonical=L-1須在drain內被拒。
            // 三張圖由同一個工廠建出，只差canonical一維：以Limits.standard()為底，量測用的就是Limits.standard()本身。
            var standardLimits=Minecraft121SettingsGraph.Limits.standard();
            java.util.function.LongFunction<Minecraft121SettingsGraph> graphWithCanonical=canonical->new Minecraft121SettingsGraph(
                    new Minecraft121SettingsGraph.Limits(standardLimits.nodes(),standardLimits.edges(),standardLimits.states(),
                            standardLimits.resources(),standardLimits.raw(),standardLimits.totalRaw(),canonical,standardLimits.depth()));
            // ROOT payload與reference都在呼叫端的rejects之外完成，回傳尚未drain的closure。
            java.util.function.Function<Minecraft121SettingsGraph,Minecraft121RegistryClosure> poolClosure=g->{
                var c=new Minecraft121RegistryClosure(g,f.context);g.payload(ROOT,NbtInt.of(1));c.reference(ROOT,"pool",poolKey("test:pool"));return c;};
            var standard=graphWithCanonical.apply(standardLimits.canonical());poolClosure.apply(standard).drain();
            byte[] expected=standard.finish();long boundary=expected.length;
            System.out.println("TEMPLATE_CANONICAL_L="+boundary);
            assertAll(
                    ()->assertAll("subcase=canonical=L",()->{
                        var g=graphWithCanonical.apply(boundary);poolClosure.apply(g).drain();
                        assertArrayEquals(expected,g.finish(),"canonical恰為L時須完成且bytes與標準limits相同");}),
                    ()->assertAll("subcase=canonical=L-1",()->{
                        var g=graphWithCanonical.apply(boundary-1);var c=poolClosure.apply(g);
                        rejects("BUDGET_CANONICAL",c::drain);rejects("GRAPH_FAILED",g::finish);}));
        }
    }
    private static Minecraft121RegistryClosure repeatedTemplate(Minecraft121SettingsGraph g,PoolFixture f,int occurrences) {
        g.payload(ROOT,NbtInt.of(1));var c=new Minecraft121RegistryClosure(g,f.context);
        for(int j=0;j<occurrences;j++)c.template(ROOT,"repeat-"+j,net.minecraft.util.Identifier.of("test:repeat"),
                Minecraft121TemplateSettingsAdapter.Use.EXACT_SINGLE,"budget");
        return c;
    }
    @Test void templateTotalRawAllowsOneChargeAndRejectsAccumulation(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        // 任何lease之前先算blank charge：它是本測試的BUDGET_TOTAL_RAW邊界，也讓JVM首次的原生blank template載入落在lease外（暖機）。
        long charge=Minecraft121TemplateValueContracts.measure(new net.minecraft.structure.StructureTemplate().writeNbt(new NbtCompound()),0);
        try(var f=new PoolFixture(root,single("test:a"),single("test:b"))) {
            var below=limited(100,100,100,10,10000,charge-1,100000,128);
            var once=limited(100,100,100,10,10000,charge,100000,128);
            var twice=limited(100,100,100,10,10000,charge,100000,128);
            assertAll(
                    ()->assertAll("subcase=totalRaw=charge-1,occurrences=1",()->{
                        var c=repeatedTemplate(below,f,1);rejects("BUDGET_TOTAL_RAW",c::drain);rejects("GRAPH_FAILED",below::finish);}),
                    ()->assertAll("subcase=totalRaw=charge,occurrences=1",()->{
                        repeatedTemplate(once,f,1).drain();assertTrue(once.finish().length>0,"一份charge足夠一次occurrence");}),
                    ()->assertAll("subcase=totalRaw=charge,occurrences=2",()->{
                        var c=repeatedTemplate(twice,f,2);rejects("BUDGET_TOTAL_RAW",c::drain);rejects("GRAPH_FAILED",twice::finish);}));
        }
    }

    @Test void nativeSingleCodecMissingProcessorRegistryDiagnostic() {
        var ops=new net.minecraft.registry.DynamicRegistryManager.ImmutableImpl(java.util.List.of(poolRegistry(),net.minecraft.registry.Registries.BLOCK)).getOps(NbtOps.INSTANCE);
        var codec=net.minecraft.structure.pool.SinglePoolElement.CODEC.codec();var encoded=codec.encodeStart(ops,single("test:shared"));
        String message=encoded.error().map(com.mojang.serialization.DataResult.Error::message).orElseGet(()->
            codec.parse(ops,encoded.getOrThrow()).error().orElseThrow().message());
        System.out.println("MISSING_PROCESSOR_REGISTRY_NATIVE_CAUSE="+message);
        assertTrue(message.contains("processor_list"),message);
    }

    // ===== C1d-D1b-1：BLOCK static registry leaf（只經closure的既有API；預期payload由測試端獨立算出，不經production leaf） =====
    private static final String BLOCK_LEAF_CONTRACT="quantumchamber:m6-static-block-leaf-v1";
    private static net.minecraft.registry.RegistryKey<net.minecraft.block.Block> blockKey(String id) {
        return net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.BLOCK,net.minecraft.util.Identifier.of(id));
    }
    /**
     * 測試端獨立算出的BLOCK leaf：沿用B28的DefaultState（NbtHelper.fromBlockState）與PropertyDomains（getValues的原生次序）形狀；
     * vanilla block的RequiredFeatures直接寫成["minecraft:vanilla"]，不經FEATURE_MANAGER。
     */
    @SuppressWarnings({"rawtypes","unchecked"})
    private static NbtCompound expectedBlockLeaf(net.minecraft.block.Block block) {
        var leaf=new NbtCompound();leaf.putString("Contract",BLOCK_LEAF_CONTRACT);
        leaf.put("DefaultState",NbtHelper.fromBlockState(block.getDefaultState()));
        var domains=new NbtCompound();
        for(var property:block.getStateManager().getProperties()) {
            var values=new NbtList();
            for(var value:property.getValues())values.add(NbtString.of(((net.minecraft.state.property.Property)property).name((Comparable)value)));
            domains.put(property.getName(),values);
        }
        leaf.put("PropertyDomains",domains);
        var features=new NbtList();features.add(NbtString.of("minecraft:vanilla"));leaf.put("RequiredFeatures",features);
        return leaf;
    }
    /** 單一NBT值在canonical中的payload bytes（以只含ROOT的圖編碼後取出；canonicalNodes在Minecraft121RegistryLeafTestFixtures）。 */
    private static byte[] payloadBytes(NbtElement value) {
        return canonicalNodes(bytes(value)).nodes().get(ROOT);
    }
    private static java.util.Set<String> blockNodeIds(CanonicalGraph graph) {
        var ids=new java.util.TreeSet<String>();
        for(var key:graph.nodes().keySet())
            if(key.kind()==Minecraft121SettingsGraph.Kind.REGISTRY&&key.registry().equals(net.minecraft.registry.RegistryKeys.BLOCK.getValue().toString()))ids.add(key.id());
        return ids;
    }
    private static java.util.List<String> paletteNames(NbtCompound raw) {
        var names=new java.util.ArrayList<String>();
        for(var entry:raw.getList("palette",NbtElement.COMPOUND_TYPE))names.add(((NbtCompound)entry).getString("Name"));
        return names;
    }
    /** 在任何lease之外先走一次vanilla模板會用到的原生路徑（blank charge、隔離重建、palette的BlockState codec與NbtHelper），只降低冷成本落在lease內的風險。 */
    private static void warmVanillaTemplate(PoolFixture f,NbtCompound raw) {
        Minecraft121TemplateValueContracts.measure(new net.minecraft.structure.StructureTemplate().writeNbt(new NbtCompound()),0);
        var lookup=net.minecraft.registry.Registries.BLOCK.getReadOnlyWrapper();
        var rebuilt=new net.minecraft.structure.StructureTemplate();rebuilt.readNbt(lookup,raw.copy());
        Minecraft121TemplateValueContracts.measure(rebuilt.writeNbt(new NbtCompound()),0);
        var ops=f.registries.getOps(NbtOps.INSTANCE);
        for(var entry:raw.getList("palette",NbtElement.COMPOUND_TYPE)) {
            var state=net.minecraft.block.BlockState.CODEC.parse(ops,entry).getOrThrow();
            NbtHelper.toBlockState(lookup,NbtHelper.fromBlockState(state));
        }
    }

    @Test void blockRegistryLeafClosesNamedReferenceAndEntry() {
        var chest=net.minecraft.block.Blocks.CHEST;
        var g=graph();var c=closure(g,net.minecraft.registry.Registries.BLOCK);
        c.reference(ROOT,"stone",blockKey("minecraft:stone"));c.entry(ROOT,"chest",chest.getRegistryEntry());c.drain();
        var expected=graph();
        expected.payload(blockNode("minecraft:stone"),expectedBlockLeaf(net.minecraft.block.Blocks.STONE));
        expected.payload(blockNode("minecraft:chest"),expectedBlockLeaf(chest));
        expected.expanded(expected.reference(ROOT,"stone",blockNode("minecraft:stone"),"ordinary","required"));
        expected.expanded(expected.reference(ROOT,"chest",blockNode("minecraft:chest"),"ordinary","entry"));
        assertArrayEquals(expected.finish(),g.finish(),"named reference與entry兩條邊都保留，payload等於另一張圖獨立算出的BLOCK leaf");
    }
    @Test void templatePaletteBlocksCloseThroughStaticLeaf(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        String id="minecraft:fossil/skull_1";
        try(var f=new PoolFixture(root,single(id))) {
            var raw=f.presentVanilla(id);var palette=paletteNames(raw);
            assertEquals(java.util.List.of("minecraft:bone_block","minecraft:bone_block","minecraft:bone_block"),palette,
                    "fixture前提：skull_1的palette是bone_block的三個axis");
            // 任何lease之前先暖機，只降低風險：pool codec的encode、vanilla模板的隔離重建與palette的原生state路徑。
            warmPoolCodec(f);warmVanillaTemplate(f,raw);
            var g=graph();var c=new Minecraft121RegistryClosure(g,f.context);c.reference(ROOT,"pool",poolKey("test:pool"));c.drain();
            var canonical=canonicalNodes(g.finish());
            var template=new Minecraft121SettingsGraph.Key(Minecraft121SettingsGraph.Kind.TEMPLATE,"minecraft:structure",id);
            var paletteTargets=canonical.edges().stream().filter(e->e.from().equals(template)&&e.path().startsWith("palettes/0/"))
                    .map(e->e.target().toString()).sorted().toList();
            var expectedTargets=palette.stream().map(name->blockNode(name).toString()).sorted().toList();
            assertAll(
                    ()->assertEquals(expectedTargets,paletteTargets,"(i) palette的每一項都有一條指向REGISTRY BLOCK node的邊"),
                    ()->assertEquals(new java.util.TreeSet<>(palette),blockNodeIds(canonical),"(iii) BLOCK node集合恰好等於palette的block集合"),
                    ()->{for(String block:blockNodeIds(canonical))assertArrayEquals(payloadBytes(expectedBlockLeaf(
                            net.minecraft.registry.Registries.BLOCK.get(net.minecraft.util.Identifier.of(block)))),
                            canonical.nodes().get(blockNode(block)),"(ii) "+block+"的payload bytes須等於獨立算出的BLOCK leaf");});
        }
    }
    @Test void blockLeafRejectsForeignRegistryInstance() {
        // 局部registry是新物件，不登記到Registries.REGISTRIES；STONE以standalone entry加入，不改動全域registry或STONE本身。
        var local=new net.minecraft.registry.SimpleRegistry<net.minecraft.block.Block>(net.minecraft.registry.RegistryKeys.BLOCK,
                com.mojang.serialization.Lifecycle.stable());
        local.add(blockKey("minecraft:stone"),net.minecraft.block.Blocks.STONE,net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);local.freeze();
        var g=graph();var c=closure(g,local);c.reference(ROOT,"stone",blockKey("minecraft:stone"));
        rejects("STATIC_REGISTRY_OWNER_MISMATCH",c::drain);rejects("GRAPH_FAILED",g::finish);
    }
    @Test void blockLeafRejectsForeignSourceBlock() {
        // ModBlocks的既有class init已在bootstrapRegistryFixture觸發（static registry freeze之前）；本測試只讀，不新增任何註冊。
        // bulkhead帶mod enum MEMBRANE，拿掉source check時仍會在property步驟被拒；chamber_controller的property都是原生類別（facing的
        // DirectionProperty、M9 lamp的IntProperty），payload不含Settings，拿掉source check就會被ACCEPTED，證明source check是只用原生property的mod Block子類的唯一防線。
        assertAll(
                ()->assertAll("subcase=quantum_bulkhead",()->foreignSourceBlockRejected(
                        dev.quantumchamber.registry.ModBlocks.QUANTUM_BULKHEAD,"quantumchamber:quantum_bulkhead")),
                ()->assertAll("subcase=chamber_controller",()->{
                    var controller=dev.quantumchamber.registry.ModBlocks.CHAMBER_CONTROLLER;
                    var properties=java.util.List.copyOf(controller.getStateManager().getProperties());
                    assertEquals(java.util.List.of(net.minecraft.state.property.Properties.HORIZONTAL_FACING,dev.quantumchamber.chamber.ChamberControllerBlock.LAMP),
                            properties,"fixture前提：恰為facing與lamp兩個property");
                    assertTrue(properties.stream().allMatch(property->property.getClass()==net.minecraft.state.property.DirectionProperty.class
                            ||property.getClass()==net.minecraft.state.property.IntProperty.class),"fixture前提：每個property都是原生類別（DirectionProperty、IntProperty）");
                    foreignSourceBlockRejected(controller,"quantumchamber:chamber_controller");}));
    }
    private static void foreignSourceBlockRejected(net.minecraft.block.Block block,String id) {
        var key=blockKey(id);
        assertSame(block,net.minecraft.registry.Registries.BLOCK.get(key),"fixture前提：已在全域BLOCK registry");
        var g=graph();var c=closure(g,net.minecraft.registry.Registries.BLOCK);c.reference(ROOT,"foreign",key);
        rejects("NATIVE_DEFINITION_SOURCE",c::drain);rejects("GRAPH_FAILED",g::finish);
    }
    @Test void blockPayloadSeamRejectsForeignSourceBlock() {
        // D1b-3-0 S0-5 RED：seam自行驗block class的source，不依賴呼叫端block(...)已驗。放在Canon是因為ModBlocks只在本類的
        // bootstrapRegistryFixture初始化（LeafTest不引用ModBlocks）；本測試只讀。bulkhead帶mod enum MEMBRANE，seam不驗source時
        // 停在property步驟；chamber_controller的property都是原生類別（facing、M9 lamp），seam不驗source時會回傳payload。
        java.util.function.Function<net.minecraft.block.Block,org.junit.jupiter.api.function.Executable> seam=
                block->()->Minecraft121RegistryLeafContracts.blockPayload(block,block.getDefaultState());
        assertAll(
                ()->assertAll("subcase=quantum_bulkhead",()->rejects("NATIVE_DEFINITION_SOURCE",
                        seam.apply(dev.quantumchamber.registry.ModBlocks.QUANTUM_BULKHEAD))),
                ()->assertAll("subcase=chamber_controller",()->rejects("NATIVE_DEFINITION_SOURCE",
                        seam.apply(dev.quantumchamber.registry.ModBlocks.CHAMBER_CONTROLLER))));
    }
    @Test void blockLeafMissingTargetAndBlockOnlyIdInItemRegistry() {
        var g=graph();var c=closure(g,net.minecraft.registry.Registries.BLOCK);c.reference(ROOT,"missing",blockKey("minecraft:not_a_block"));
        rejects("REQUIRED_REGISTRY_TARGET_MISSING",c::drain);rejects("GRAPH_FAILED",g::finish);
        var fire=net.minecraft.util.Identifier.ofVanilla("fire");var items=net.minecraft.registry.Registries.ITEM;
        assertTrue(net.minecraft.registry.Registries.BLOCK.containsId(fire),"fixture前提：fire是block");
        assertFalse(items.containsId(fire),"fixture前提：fire沒有item");
        assertSame(items.get(items.getDefaultId()),items.get(fire),"fixture前提：DefaultedRegistry的get(Identifier)會回落到air");
        var registries=new net.minecraft.registry.DynamicRegistryManager.ImmutableImpl(java.util.List.of(net.minecraft.registry.Registries.BLOCK,items));
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            var h=graph();var d=new Minecraft121RegistryClosure(h,registries,resources);
            d.reference(ROOT,"block-only",net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.ITEM,fire));
            rejects("REQUIRED_REGISTRY_TARGET_MISSING",d::drain);rejects("GRAPH_FAILED",h::finish);
        } finally {resources.close();}
    }
    @Test void blockLeafInlineDirectEntryRejected() {
        var g=graph();var c=closure(g,net.minecraft.registry.Registries.BLOCK);
        rejects("UNSUPPORTED_INLINE_ENTRY",()->c.entry(ROOT,"inline",net.minecraft.registry.entry.RegistryEntry.of(net.minecraft.block.Blocks.STONE)));
        rejects("GRAPH_FAILED",g::finish);
    }
    @Test void blockLeafSharedNodeKeepsEveryOccurrenceEdge() {
        var g=graph();var c=closure(g,net.minecraft.registry.Registries.BLOCK);
        c.reference(ROOT,"first",blockKey("minecraft:stone"));c.reference(ROOT,"second",blockKey("minecraft:stone"));c.drain();
        // 只守occurrence的保留：一個BLOCK node，兩條edge都完成（finish要求每個occurrence都已完成）；不涉及leaf的子邊。
        var canonical=canonicalNodes(g.finish());var stone=blockNode("minecraft:stone");
        assertEquals(java.util.Set.of(ROOT,stone),canonical.nodes().keySet());
        assertEquals(java.util.List.of(new CanonicalEdge(ROOT,"first",stone,"ordinary","required"),
                new CanonicalEdge(ROOT,"second",stone,"ordinary","required")),canonical.edges());
    }
    @Test void templatePaletteReferencesChargeEdgeBudgetPerUse(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        String id="minecraft:fossil/skull_1";
        try(var f=new PoolFixture(root)) {
            var raw=f.presentVanilla(id);int palette=paletteNames(raw).size();
            assertEquals(3,palette,"fixture前提：skull_1的palette有三項，全是bone_block");
            // 任何lease之前先暖機，只降低風險。
            warmVanillaTemplate(f,raw);
            // 直接引用模板（不經pool）：ROOT→template一條，palette每一項各一條；BLOCK leaf沒有子邊。
            // 這守的是TemplateValueContracts的palette reference逐次計費：同一個BLOCK node被引用三次，每次各收一條edge預算。
            // 恰好足夠時drain與finish都完成；少一條時，第三次palette引用在drain內被拒（早於任何BLOCK leaf）。
            long needed=1+palette;var standardLimits=Minecraft121SettingsGraph.Limits.standard();
            java.util.function.LongFunction<Minecraft121SettingsGraph> graphWithEdges=edges->new Minecraft121SettingsGraph(
                    new Minecraft121SettingsGraph.Limits(standardLimits.nodes(),edges,standardLimits.states(),standardLimits.resources(),
                            standardLimits.raw(),standardLimits.totalRaw(),standardLimits.canonical(),standardLimits.depth()));
            // ROOT payload與template reference都在呼叫端的rejects之外完成，回傳尚未drain的closure。
            java.util.function.Function<Minecraft121SettingsGraph,Minecraft121RegistryClosure> templateClosure=g->{
                var c=new Minecraft121RegistryClosure(g,f.context);g.payload(ROOT,NbtInt.of(1));
                c.template(ROOT,"template",net.minecraft.util.Identifier.of(id),Minecraft121TemplateSettingsAdapter.Use.EXACT_SINGLE,"palette-budget");
                return c;};
            assertAll(
                    ()->assertAll("subcase=edges=1+palette（恰好足夠）",()->{
                        var g=graphWithEdges.apply(needed);templateClosure.apply(g).drain();var canonical=canonicalNodes(g.finish());
                        var paletteEdges=canonical.edges().stream().filter(e->e.path().startsWith("palettes/0/")).toList();
                        assertEquals(needed,canonical.edges().size(),"每條edge都保留");
                        assertEquals(palette,paletteEdges.size(),"palette每次引用都有自己的edge");
                        assertTrue(paletteEdges.stream().allMatch(e->e.target().equals(blockNode("minecraft:bone_block"))),"三次引用指向同一個BLOCK node");
                        assertEquals(java.util.Set.of("minecraft:bone_block"),blockNodeIds(canonical),"共用一個BLOCK node");}),
                    ()->assertAll("subcase=edges=palette（恰好不足）",()->{
                        var g=graphWithEdges.apply(needed-1);var c=templateClosure.apply(g);
                        rejects("BUDGET_EDGES",c::drain);rejects("GRAPH_FAILED",g::finish);}));
        }
    }

    // ===== C1d-D1b-2：ITEM static registry leaf（只經closure的既有API；預期payload由測試端獨立算出，不經production leaf） =====
    // 不引用ModItems（引用會觸發全域Item註冊；Canon的EndFixture會freeze static registry），也不註冊任何Item或Block。
    private static final String ITEM_LEAF_CONTRACT="quantumchamber:m6-static-item-leaf-v1";
    private static net.minecraft.registry.RegistryKey<net.minecraft.item.Item> itemKey(String id) {
        return net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.ITEM,net.minecraft.util.Identifier.of(id));
    }
    /**
     * 測試端獨立算出的ITEM leaf：DefaultComponents以plain NbtOps對item.getComponents()做原生ComponentMap.CODEC編碼
     * （不經production的RegistryOps、白名單與roundtrip）；vanilla item的RequiredFeatures直接寫成["minecraft:vanilla"]。
     */
    private static NbtCompound expectedItemLeaf(net.minecraft.item.Item item) {
        var leaf=new NbtCompound();leaf.putString("Contract",ITEM_LEAF_CONTRACT);
        leaf.put("DefaultComponents",net.minecraft.component.ComponentMap.CODEC.encodeStart(NbtOps.INSTANCE,item.getComponents()).getOrThrow());
        var features=new NbtList();features.add(NbtString.of("minecraft:vanilla"));leaf.put("RequiredFeatures",features);
        return leaf;
    }
    private static java.util.Set<String> itemNodeIds(CanonicalGraph graph) {
        var ids=new java.util.TreeSet<String>();
        for(var key:graph.nodes().keySet())
            if(key.kind()==Minecraft121SettingsGraph.Kind.REGISTRY&&key.registry().equals(net.minecraft.registry.RegistryKeys.ITEM.getValue().toString()))ids.add(key.id());
        return ids;
    }
    /** 模板blocks中每個BE的Items項（回傳的是raw內的活參照；要改值請先copy整份模板）。 */
    private static java.util.List<NbtCompound> templateItemStacks(NbtCompound raw) {
        var stacks=new java.util.ArrayList<NbtCompound>();
        for(var entry:raw.getList("blocks",NbtElement.COMPOUND_TYPE)) {
            var block=(NbtCompound)entry;
            if(block.contains("nbt"))for(var item:block.getCompound("nbt").getList("Items",NbtElement.COMPOUND_TYPE))stacks.add((NbtCompound)item);
        }
        return stacks;
    }
    /**
     * 在任何lease之外先走一次模板BE item與palette leaf會用到的路徑：ItemStack codec、ComponentMap codec（D1b-3a起ITEM leaf與
     * closure用同一份lease registries的RegistryOps），以及palette block的BLOCK leaf seam；只降低冷成本落在lease內的風險。
     */
    private static void warmTemplateItems(PoolFixture f,NbtCompound raw) {
        var ops=f.registries.getOps(NbtOps.INSTANCE);
        var codec=net.minecraft.component.ComponentMap.CODEC;
        for(var stack:templateItemStacks(raw)) {
            var components=net.minecraft.item.ItemStack.CODEC.parse(ops,stack).getOrThrow().getItem().getComponents();
            codec.parse(ops,codec.encodeStart(ops,components).getOrThrow()).getOrThrow();
        }
        for(String name:new java.util.TreeSet<>(paletteNames(raw))) {
            var block=net.minecraft.registry.Registries.BLOCK.get(net.minecraft.util.Identifier.of(name));
            Minecraft121RegistryLeafContracts.blockPayload(block,block.getDefaultState());
        }
    }
    /** 經pool引用模板、drain並finish；同一個fixture可重複呼叫（capture每次重讀saved來源）。 */
    private static byte[] closePoolTemplate(PoolFixture f) {
        var g=graph();var c=new Minecraft121RegistryClosure(g,f.context);c.reference(ROOT,"pool",poolKey("test:pool"));c.drain();
        return g.finish();
    }

    /** ITEM leaf的closure：registries是fixture的lease聯集（全域ITEM、DATA_COMPONENT_TYPE、BLOCK、ATTRIBUTE、STATUS_EFFECT）。 */
    private static Minecraft121RegistryClosure itemClosure(Minecraft121SettingsGraph g,net.minecraft.registry.DynamicRegistryManager registries) {
        return new Minecraft121RegistryClosure(g,registries,new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of()));
    }
    @Test void itemRegistryLeafClosesNamedReference() {
        var diamond=net.minecraft.item.Items.DIAMOND;
        var g=graph();var c=itemClosure(g,withItemLeafRegistries());
        c.reference(ROOT,"diamond",itemKey("minecraft:diamond"));c.drain();
        var expected=graph();
        expected.payload(itemNode("minecraft:diamond"),expectedItemLeaf(diamond));
        expected.expanded(expected.reference(ROOT,"diamond",itemNode("minecraft:diamond"),"ordinary","required"));
        assertArrayEquals(expected.finish(),g.finish(),"named reference的邊保留，payload等於另一張圖獨立算出的ITEM leaf");
    }
    @Test void itemLeafClosureAcceptsLiteralAndEmptyDefaults() {
        // D1b-3a：只帶literal或空DEFAULT（加上D1b-2已審型別）的vanilla item經closure閉合；payload等於另一張圖獨立算出的leaf
        // （plain NbtOps編碼），每條named reference的邊都保留。
        var ids=java.util.List.of("minecraft:netherite_ingot","minecraft:experience_bottle","minecraft:potion","minecraft:barrel",
                "minecraft:shield","minecraft:crossbow");
        var g=graph();var c=itemClosure(g,withItemLeafRegistries());
        for(String id:ids)c.reference(ROOT,id,itemKey(id));
        c.drain();
        var expected=graph();
        for(String id:ids) {
            expected.payload(itemNode(id),expectedItemLeaf(net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of(id))));
            expected.expanded(expected.reference(ROOT,id,itemNode(id),"ordinary","required"));
        }
        assertArrayEquals(expected.finish(),g.finish(),"6個item都閉合，payload等於獨立算出的ITEM leaf");
    }
    @Test void itemLeafClosureRejectsLeaseWithoutComponentRegistryIdentity() {
        // D1b-3a：closure把自己的lease registries交給ITEM leaf；component codec要求的static registry缺席或不是全域物件時，在codec之前
        // fail closed，graph失效。以DATA_COMPONENT_TYPE為例（每個registry的子案在LeafTest）。
        var dataComponentType=net.minecraft.registry.RegistryKeys.DATA_COMPONENT_TYPE;
        assertAll(
                ()->assertAll("subcase=lease缺DATA_COMPONENT_TYPE",()->{
                    var g=graph();var c=itemClosure(g,itemLeafRegistriesWithout(dataComponentType));
                    c.reference(ROOT,"diamond",itemKey("minecraft:diamond"));
                    rejects("REQUIRED_REGISTRY_MISSING",c::drain);rejects("GRAPH_FAILED",g::finish);}),
                ()->assertAll("subcase=lease的DATA_COMPONENT_TYPE是另一個物件",()->{
                    var g=graph();var c=itemClosure(g,itemLeafRegistriesWithForeign(dataComponentType));
                    c.reference(ROOT,"diamond",itemKey("minecraft:diamond"));
                    rejects("STATIC_REGISTRY_OWNER_MISMATCH",c::drain);rejects("GRAPH_FAILED",g::finish);}));
    }
    @Test void templateChestBlockAndItemLeavesCloseWithoutDummyPayload(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        String id="minecraft:woodland_mansion/1x2_a4";String sapling="minecraft:dark_oak_sapling";
        try(var f=new PoolFixture(root,single(id))) {
            var raw=f.presentVanilla(id);var palette=paletteNames(raw);var stacks=templateItemStacks(raw);
            var blockIds=new java.util.TreeSet<>(java.util.List.of("minecraft:air","minecraft:birch_planks","minecraft:chest",sapling,
                    "minecraft:dirt","minecraft:green_carpet","minecraft:ladder","minecraft:oak_planks"));
            assertAll("fixture前提",
                    ()->assertEquals(10,palette.size(),"palette有10項"),
                    // 複審Minor #1：ladder佔3個state（facing east／west／south），10項只對應8個block id。
                    ()->assertEquals(blockIds,new java.util.TreeSet<>(palette),"10項palette對應8個block id"),
                    ()->assertEquals(java.util.List.of(sapling+"*9",sapling+"*10",sapling+"*9"),
                            stacks.stream().map(s->s.getString("id")+"*"+s.getInt("count")).toList(),"chest內3疊dark_oak_sapling"),
                    ()->assertTrue(stacks.stream().noneMatch(s->s.contains("components")),"item沒有raw components"));
            // 任何lease之前先暖機，只降低風險：pool codec的encode、模板隔離重建與palette原生state路徑、BE item的codec與BLOCK leaf seam。
            warmPoolCodec(f);warmVanillaTemplate(f,raw);warmTemplateItems(f,raw);
            var first=closePoolTemplate(f);var canonical=canonicalNodes(first);
            var template=new Minecraft121SettingsGraph.Key(Minecraft121SettingsGraph.Kind.TEMPLATE,"minecraft:structure",id);
            var itemEdges=canonical.edges().stream().filter(e->e.target().equals(itemNode(sapling))).toList();
            var effective=canonical.nodes().keySet().stream().filter(k->k.kind()==Minecraft121SettingsGraph.Kind.RESOLVED
                    &&k.registry().equals("quantumchamber:template_components")).toList();
            assertAll(
                    ()->assertEquals(blockIds,blockNodeIds(canonical),"BLOCK node集合恰為palette的8個block id"),
                    ()->{for(String block:blockIds)assertArrayEquals(payloadBytes(expectedBlockLeaf(
                            net.minecraft.registry.Registries.BLOCK.get(net.minecraft.util.Identifier.of(block)))),
                            canonical.nodes().get(blockNode(block)),block+"的payload bytes須等於獨立算出的BLOCK leaf");},
                    ()->assertEquals(java.util.Set.of(sapling),itemNodeIds(canonical),"ITEM node恰為dark_oak_sapling"),
                    ()->assertArrayEquals(payloadBytes(expectedItemLeaf(net.minecraft.item.Items.DARK_OAK_SAPLING)),
                            canonical.nodes().get(itemNode(sapling)),"ITEM payload等於獨立算出的leaf，不是假payload"),
                    ()->assertEquals(3,itemEdges.size(),"3疊item各自一條ITEM邊"),
                    ()->assertTrue(itemEdges.stream().allMatch(e->e.from().equals(template)&&e.path().matches("palettes/0/blocks/\\d+/Items/\\d+/id")),
                            "ITEM邊都來自模板的BE Items"),
                    ()->assertEquals(3,effective.size(),"RESOLVED effective components有3個"),
                    ()->assertTrue(canonical.edges().stream().noneMatch(e->e.from().kind()==Minecraft121SettingsGraph.Kind.REGISTRY
                            &&(e.from().registry().equals("minecraft:block")||e.from().registry().equals("minecraft:item"))),
                            "這個模板的BLOCK leaf與ITEM leaf（sapling的default只有不帶ref的已審型別）沒有出發邊，所以沒有Block↔Item邊"));
            // raw count 9→8：覆寫同一個saved來源；只改模板內容，canonical須改變，ITEM leaf的payload不受count影響。
            var changed=raw.copy();var firstStack=templateItemStacks(changed).get(0);
            assertEquals(9,firstStack.getInt("count"),"fixture前提：第一疊count為9");firstStack.putInt("count",8);
            f.presentNbt(id,changed);
            var second=closePoolTemplate(f);
            assertFalse(Arrays.equals(first,second),"raw count 9→8時canonical須改變");
            assertArrayEquals(canonical.nodes().get(itemNode(sapling)),canonicalNodes(second).nodes().get(itemNode(sapling)),
                    "count只在模板payload，ITEM leaf不變");
            assertFalse(Arrays.equals(canonical.nodes().get(template),canonicalNodes(second).nodes().get(template)),"模板payload隨count改變");
        }
    }
    @Test void templateItemDefaultsRejectedWithoutRawComponents(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        // 複審Minor #3：food與tool兩條default路徑各用一個合成模板、各自一個子案；同一模板內第一個被拒後capture就中止，另一條會測不到。
        // 兩個item都不帶raw components，所以擋下的是default路徑（TemplateValueContracts.components對有效component的白名單）。
        assertAll(
                ()->assertAll("subcase=chest內golden_apple（default帶food）",()->templateDefaultRejected(root.resolve("chest"),
                        "minecraft:chest","minecraft:golden_apple",net.minecraft.component.DataComponentTypes.FOOD)),
                ()->assertAll("subcase=furnace內wooden_shovel（default帶tool）",()->templateDefaultRejected(root.resolve("furnace"),
                        "minecraft:furnace","minecraft:wooden_shovel",net.minecraft.component.DataComponentTypes.TOOL)));
    }
    private static void templateDefaultRejected(java.nio.file.Path root,String container,String item,
            net.minecraft.component.ComponentType<?> unreviewed) throws Exception {
        var template=singleItemTemplate(container,item);
        assertFalse(templateItemStacks(template).get(0).contains("components"),"fixture前提：item沒有raw components");
        assertTrue(net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of(item)).getComponents().contains(unreviewed),
                "fixture前提：default帶未審component");
        String id="test:defaults";
        try(var f=new PoolFixture(root,single(id))) {
            f.presentNbt(id,template);
            var g=graph();var c=new Minecraft121RegistryClosure(g,f.context);c.reference(ROOT,"pool",poolKey("test:pool"));
            rejects("UNSUPPORTED_TEMPLATE_COMPONENT",c::drain);rejects("GRAPH_FAILED",g::finish);
        }
    }
    @Test void sameIdBlockAndItemRemainDistinctNodes() {
        // 設計原列stone與chest；D1b-2時chest的ITEM default帶minecraft:container（當時不在白名單；D1b-3a起空DEFAULT已審），
        // 所以第二個同id用dark_oak_sapling（BlockItem＋SaplingBlock，default只有baseline）。stone的ITEM也是BlockItem。
        var registries=withItemLeafRegistries();
        var resources=new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of());
        try {
            var ids=java.util.List.of("minecraft:stone","minecraft:dark_oak_sapling");
            var g=graph();var c=new Minecraft121RegistryClosure(g,registries,resources);
            for(int i=0;i<ids.size();i++){c.reference(ROOT,"block/"+i,blockKey(ids.get(i)));c.reference(ROOT,"item/"+i,itemKey(ids.get(i)));}
            c.drain();var canonical=canonicalNodes(g.finish());
            var checks=new java.util.ArrayList<org.junit.jupiter.api.function.Executable>();
            checks.add(()->assertEquals(new java.util.TreeSet<>(ids),blockNodeIds(canonical),"BLOCK node"));
            checks.add(()->assertEquals(new java.util.TreeSet<>(ids),itemNodeIds(canonical),"ITEM node"));
            checks.add(()->assertEquals(1+2*ids.size(),canonical.nodes().size(),"同id的BLOCK與ITEM是不同的typed node"));
            for(String id:ids)checks.add(()->assertAll(id,
                    ()->assertArrayEquals(payloadBytes(expectedBlockLeaf(net.minecraft.registry.Registries.BLOCK.get(net.minecraft.util.Identifier.of(id)))),
                            canonical.nodes().get(blockNode(id))),
                    ()->assertArrayEquals(payloadBytes(expectedItemLeaf(net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of(id)))),
                            canonical.nodes().get(itemNode(id))),
                    ()->assertFalse(Arrays.equals(canonical.nodes().get(blockNode(id)),canonical.nodes().get(itemNode(id))),"payload不同")));
            assertAll(checks);
        } finally {resources.close();}
    }
    @Test void itemLeafRequiredRegistryMissingRejects() {
        var g=graph();var c=closure(g,net.minecraft.registry.Registries.BLOCK);c.reference(ROOT,"diamond",itemKey("minecraft:diamond"));
        rejects("REQUIRED_REGISTRY_MISSING",c::drain);rejects("GRAPH_FAILED",g::finish);
    }
    @Test void itemLeafRejectsForeignRegistryInstance() {
        // 局部registry是新物件，不登記到Registries.REGISTRIES；DIAMOND以standalone entry加入，不改動全域registry或DIAMOND本身。
        var local=new net.minecraft.registry.SimpleRegistry<net.minecraft.item.Item>(net.minecraft.registry.RegistryKeys.ITEM,
                com.mojang.serialization.Lifecycle.stable());
        local.add(itemKey("minecraft:diamond"),net.minecraft.item.Items.DIAMOND,net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);local.freeze();
        var g=graph();var c=closure(g,local);c.reference(ROOT,"diamond",itemKey("minecraft:diamond"));
        rejects("STATIC_REGISTRY_OWNER_MISMATCH",c::drain);rejects("GRAPH_FAILED",g::finish);
    }

    // ===== C1d-D1b-3b：ITEM leaf的出邊與ATTRIBUTE／STATUS_EFFECT static leaf（預期圖由測試端獨立組出，不經production leaf） =====
    private static net.minecraft.registry.RegistryKey<net.minecraft.entity.attribute.EntityAttribute> attributeKey(String id) {
        return net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.ATTRIBUTE,net.minecraft.util.Identifier.of(id));
    }
    private static net.minecraft.registry.RegistryKey<net.minecraft.entity.effect.StatusEffect> effectKey(String id) {
        return net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.STATUS_EFFECT,net.minecraft.util.Identifier.of(id));
    }
    /** ATTRIBUTE leaf的字面值：只有Contract（EntityAttribute沒有value codec，Java值不入FP）。 */
    private static NbtCompound expectedAttributeLeaf() {
        var leaf=new NbtCompound();leaf.putString("Contract","quantumchamber:m6-static-attribute-leaf-v1");return leaf;
    }
    /** STATUS_EFFECT leaf的字面值：Contract加上RequiredFeatures（vanilla effect直接寫成["minecraft:vanilla"]）。 */
    private static NbtCompound expectedStatusEffectLeaf() {
        var leaf=new NbtCompound();leaf.putString("Contract","quantumchamber:m6-static-status-effect-leaf-v1");
        var features=new NbtList();features.add(NbtString.of("minecraft:vanilla"));leaf.put("RequiredFeatures",features);
        return leaf;
    }
    /** 預期圖上一條ITEM leaf出邊：from為該ITEM node，scope ordinary，use item-default-component。 */
    private static void itemEdge(Minecraft121SettingsGraph graph,String from,String path,Minecraft121SettingsGraph.Key target) {
        graph.expanded(graph.reference(itemNode(from),path,target,"ordinary","item-default-component"));
    }
    @Test void itemLeafClosureEmitsStaticReferenceEdges() {
        // D1b-3b（設計§1.5第6、7點）：ITEM leaf寫入payload之後，default component的每個ref各成一條出邊（scope ordinary、use
        // item-default-component），target依registry成為ITEM／ATTRIBUTE／STATUS_EFFECT leaf；同一個target node只擷取一次（mace與trident
        // 共用兩個attribute），每條出邊都保留。golden_apple→regeneration／absorption、beetroot_soup→bowl、mace／trident→attack_damage／
        // attack_speed。預期圖由測試端獨立組出：ITEM payload以plain NbtOps編碼，ATTRIBUTE與STATUS_EFFECT payload寫成字面值。
        var ids=java.util.List.of("minecraft:golden_apple","minecraft:beetroot_soup","minecraft:mace","minecraft:trident");
        var g=graph();var c=itemClosure(g,withItemLeafRegistries());
        for(String id:ids)c.reference(ROOT,id,itemKey(id));
        c.drain();
        var expected=graph();
        for(String id:ids) {
            expected.payload(itemNode(id),expectedItemLeaf(net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of(id))));
            expected.expanded(expected.reference(ROOT,id,itemNode(id),"ordinary","required"));
        }
        expected.payload(itemNode("minecraft:bowl"),expectedItemLeaf(net.minecraft.item.Items.BOWL));
        for(String effect:java.util.List.of("minecraft:regeneration","minecraft:absorption"))expected.payload(effectNode(effect),expectedStatusEffectLeaf());
        for(String attribute:java.util.List.of("minecraft:generic.attack_damage","minecraft:generic.attack_speed"))
            expected.payload(attributeNode(attribute),expectedAttributeLeaf());
        String food="components/minecraft:food/",modifiers="components/minecraft:attribute_modifiers/modifiers/";
        itemEdge(expected,"minecraft:golden_apple",food+"effects/0/effect/id",effectNode("minecraft:regeneration"));
        itemEdge(expected,"minecraft:golden_apple",food+"effects/1/effect/id",effectNode("minecraft:absorption"));
        itemEdge(expected,"minecraft:beetroot_soup",food+"using_converts_to/id",itemNode("minecraft:bowl"));
        for(String weapon:java.util.List.of("minecraft:mace","minecraft:trident")) {
            itemEdge(expected,weapon,modifiers+"0/type",attributeNode("minecraft:generic.attack_damage"));
            itemEdge(expected,weapon,modifiers+"1/type",attributeNode("minecraft:generic.attack_speed"));
        }
        assertArrayEquals(expected.finish(),g.finish(),"4個item都閉合；出邊、target leaf與payload等於獨立組出的圖");
    }
    @Test void itemLeafSharedNodeEmitsOutEdgesOnce() {
        // D1b-3b spec M2（設計§1.5第7點）：ITEM node只經definitions去重展開一次，它的出邊是node定義的一部分，也只產生一次；指向同一個
        // ITEM的每條occurrence邊都保留。ROOT以兩條path引用golden_apple：預期2條ROOT邊、1個ITEM payload、2條出邊（regeneration、
        // absorption）。在occurrence層級呼叫leaf的突變（見證W-CANON-ONCE）會讓出邊倍增。
        var g=graph();var c=itemClosure(g,withItemLeafRegistries());
        c.reference(ROOT,"first",itemKey("minecraft:golden_apple"));c.reference(ROOT,"second",itemKey("minecraft:golden_apple"));
        c.drain();
        var expected=graph();
        expected.payload(itemNode("minecraft:golden_apple"),expectedItemLeaf(net.minecraft.item.Items.GOLDEN_APPLE));
        expected.expanded(expected.reference(ROOT,"first",itemNode("minecraft:golden_apple"),"ordinary","required"));
        expected.expanded(expected.reference(ROOT,"second",itemNode("minecraft:golden_apple"),"ordinary","required"));
        for(String effect:java.util.List.of("minecraft:regeneration","minecraft:absorption"))expected.payload(effectNode(effect),expectedStatusEffectLeaf());
        String food="components/minecraft:food/";
        itemEdge(expected,"minecraft:golden_apple",food+"effects/0/effect/id",effectNode("minecraft:regeneration"));
        itemEdge(expected,"minecraft:golden_apple",food+"effects/1/effect/id",effectNode("minecraft:absorption"));
        var actual=g.finish();
        var edges=canonicalNodes(actual).edges();
        assertAll(
                ()->assertEquals(2,edges.stream().filter(e->e.from().equals(ROOT)).count(),"ROOT的兩條occurrence邊都保留"),
                ()->assertEquals(2,edges.stream().filter(e->e.from().equals(itemNode("minecraft:golden_apple"))).count(),"出邊只產生一次"),
                ()->assertArrayEquals(expected.finish(),actual,"2條ROOT邊、1個ITEM payload、2條出邊，等於獨立組出的圖"));
    }
    @Test void attributeAndStatusEffectRegistryLeavesClose() {
        // D1b-3b：ATTRIBUTE與STATUS_EFFECT的registry定義從UNSUPPORTED_REGISTRY_DEFINITION變成可閉合的static leaf。同一個node被named
        // reference與entry兩條引用時只擷取一次，兩條邊都保留。
        var g=graph();var c=itemClosure(g,withItemLeafRegistries());
        c.reference(ROOT,"armor",attributeKey("minecraft:generic.armor"));
        c.entry(ROOT,"armor-entry",net.minecraft.entity.attribute.EntityAttributes.GENERIC_ARMOR);
        c.reference(ROOT,"speed",effectKey("minecraft:speed"));
        c.drain();
        var expected=graph();
        expected.payload(attributeNode("minecraft:generic.armor"),expectedAttributeLeaf());
        expected.payload(effectNode("minecraft:speed"),expectedStatusEffectLeaf());
        expected.expanded(expected.reference(ROOT,"armor",attributeNode("minecraft:generic.armor"),"ordinary","required"));
        expected.expanded(expected.reference(ROOT,"armor-entry",attributeNode("minecraft:generic.armor"),"ordinary","entry"));
        expected.expanded(expected.reference(ROOT,"speed",effectNode("minecraft:speed"),"ordinary","required"));
        assertArrayEquals(expected.finish(),g.finish(),"兩種leaf的payload與三條邊等於獨立組出的圖");
    }
    @Test void attributeAndStatusEffectLeavesRejectForeignRegistryMissingTargetAndInline() {
        // 局部registry是新物件，不登記到Registries.REGISTRIES；vanilla的值以standalone entry加入，不改動全域registry或值本身。
        // lease的registry不是全域物件→STATIC_REGISTRY_OWNER_MISMATCH；缺target→REQUIRED_REGISTRY_TARGET_MISSING；inline→
        // UNSUPPORTED_INLINE_ENTRY；同key的standAlone Reference→REGISTRY_ENTRY_OWNER_MISMATCH。
        var localAttributes=new net.minecraft.registry.SimpleRegistry<net.minecraft.entity.attribute.EntityAttribute>(
                net.minecraft.registry.RegistryKeys.ATTRIBUTE,com.mojang.serialization.Lifecycle.stable());
        localAttributes.add(attributeKey("minecraft:generic.armor"),net.minecraft.entity.attribute.EntityAttributes.GENERIC_ARMOR.value(),
                net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);localAttributes.freeze();
        var localEffects=new net.minecraft.registry.SimpleRegistry<net.minecraft.entity.effect.StatusEffect>(
                net.minecraft.registry.RegistryKeys.STATUS_EFFECT,com.mojang.serialization.Lifecycle.stable());
        localEffects.add(effectKey("minecraft:speed"),net.minecraft.entity.effect.StatusEffects.SPEED.value(),
                net.minecraft.registry.entry.RegistryEntryInfo.DEFAULT);localEffects.freeze();
        var armorKey=attributeKey("minecraft:generic.armor");
        assertAll(
                ()->assertAll("subcase=局部ATTRIBUTE registry",()->{
                    var g=graph();var c=closure(g,localAttributes);c.reference(ROOT,"armor",armorKey);
                    rejects("STATIC_REGISTRY_OWNER_MISMATCH",c::drain);rejects("GRAPH_FAILED",g::finish);}),
                ()->assertAll("subcase=局部STATUS_EFFECT registry",()->{
                    var g=graph();var c=closure(g,localEffects);c.reference(ROOT,"speed",effectKey("minecraft:speed"));
                    rejects("STATIC_REGISTRY_OWNER_MISMATCH",c::drain);rejects("GRAPH_FAILED",g::finish);}),
                ()->assertAll("subcase=缺target",()->{
                    var g=graph();var c=itemClosure(g,withItemLeafRegistries());c.reference(ROOT,"missing",attributeKey("test:missing"));
                    rejects("REQUIRED_REGISTRY_TARGET_MISSING",c::drain);rejects("GRAPH_FAILED",g::finish);}),
                ()->assertAll("subcase=inline",()->{
                    var g=graph();var c=itemClosure(g,withItemLeafRegistries());
                    rejects("UNSUPPORTED_INLINE_ENTRY",()->c.entry(ROOT,"inline",net.minecraft.registry.entry.RegistryEntry.of(
                            net.minecraft.entity.effect.StatusEffects.SPEED.value())));
                    rejects("GRAPH_FAILED",g::finish);}),
                ()->assertAll("subcase=同key的standAlone Reference",()->{
                    var g=graph();var c=itemClosure(g,withItemLeafRegistries());
                    var foreign=net.minecraft.registry.entry.RegistryEntry.Reference.standAlone(
                            net.minecraft.registry.Registries.ATTRIBUTE.getEntryOwner(),armorKey);
                    rejects("REGISTRY_ENTRY_OWNER_MISMATCH",()->c.entry(ROOT,"foreign",foreign));
                    rejects("GRAPH_FAILED",g::finish);}));
    }

    // ===== C1d-D1b-3c：TAG node單次展開（設計§4.4、設計審查M6）與tool tag rule的closure閉合（T1、T2；設計§4.3） =====
    /** 計數getAllResources的ResourceManager（每個TAG node的presence只讀一次RM，設計審查M6）；其他方法原樣委派。 */
    private static final class CountingResources implements net.minecraft.resource.ResourceManager {
        final java.util.Map<net.minecraft.util.Identifier,Integer> reads=new java.util.HashMap<>();
        private final net.minecraft.resource.ResourceManager delegate;
        CountingResources(net.minecraft.resource.ResourceManager delegate){this.delegate=delegate;}
        @Override public java.util.Set<String> getAllNamespaces(){return delegate.getAllNamespaces();}
        @Override public java.util.List<net.minecraft.resource.Resource> getAllResources(net.minecraft.util.Identifier id){
            reads.merge(id,1,Integer::sum);return delegate.getAllResources(id);
        }
        @Override public java.util.Map<net.minecraft.util.Identifier,net.minecraft.resource.Resource> findResources(String startingPath,
                java.util.function.Predicate<net.minecraft.util.Identifier> allowedPathPredicate){return delegate.findResources(startingPath,allowedPathPredicate);}
        @Override public java.util.Map<net.minecraft.util.Identifier,java.util.List<net.minecraft.resource.Resource>> findAllResources(String startingPath,
                java.util.function.Predicate<net.minecraft.util.Identifier> allowedPathPredicate){return delegate.findAllResources(startingPath,allowedPathPredicate);}
        @Override public java.util.stream.Stream<net.minecraft.resource.ResourcePack> streamResourcePacks(){return delegate.streamResourcePacks();}
        @Override public java.util.Optional<net.minecraft.resource.Resource> getResource(net.minecraft.util.Identifier id){return delegate.getResource(id);}
    }
    /** 只含root資料夾pack的RM。 */
    private static net.minecraft.resource.LifecycledResourceManagerImpl directoryResources(java.nio.file.Path root) {
        var info=new net.minecraft.resource.ResourcePackInfo("fixture",net.minecraft.text.Text.literal("fixture"),net.minecraft.resource.ResourcePackSource.NONE,
                java.util.Optional.empty());
        return new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,
                java.util.List.of(new net.minecraft.resource.DirectoryResourcePack(info,root)));
    }
    /** tag檔在RM中的id（&lt;namespace&gt;:tags/&lt;registry&gt;/&lt;path&gt;.json，與closure的presence檢查相同的寫法）。 */
    private static net.minecraft.util.Identifier tagSource(net.minecraft.registry.tag.TagKey<?> tag) {
        return net.minecraft.util.Identifier.of(tag.id().getNamespace(),
                net.minecraft.registry.RegistryKeys.getTagPath(tag.registry())+"/"+tag.id().getPath()+".json");
    }
    /** 在root下寫出tag檔；內容一律是空的values，只為通過presence檢查：成員由registry決定（closure信任registry，不讀JSON；設計§4.2 H-TAG）。 */
    private static void writeTagFiles(java.nio.file.Path root,java.util.List<? extends net.minecraft.registry.tag.TagKey<?>> tags) throws java.io.IOException {
        java.nio.file.Files.createDirectories(root);
        for(var tag:tags) {
            var source=tagSource(tag);var file=root.resolve("data/"+source.getNamespace()+"/"+source.getPath());
            java.nio.file.Files.createDirectories(file.getParent());java.nio.file.Files.writeString(file,"{\"values\":[]}");
        }
    }
    /** TAG node的payload字面值：Presence=PRESENT與依原生次序的成員id。 */
    private static NbtCompound presentTagPayload(java.util.List<String> members) {
        var payload=new NbtCompound();payload.putString("Presence","PRESENT");
        var list=new NbtList();for(String member:members)list.add(NbtString.of(member));payload.put("Members",list);
        return payload;
    }
    @Test void tagNodeExpandsMembersOnceAcrossOccurrences(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
        // 設計§4.4與設計審查M6（controller C7）：同一個TAG node被多條occurrence引用時，presence只讀一次RM，payload與成員邊只產生一次；
        // 每條occurrence的邊都保留，之後的occurrence只檢查!required||present。局部noise registry（populateTags只改該局部物件），不碰全域。
        // 預期圖由測試端獨立組出：ROOT兩條（optional與required各一）、TAG payload一次、成員邊各一條。修正前每條occurrence都重新展開：
        // 成員邊倍增、RM讀兩次（RED）。production目前沒有其他tag caller，既有測試每個tag都只有一條occurrence，所以既有bytes不變。
        var key=net.minecraft.registry.tag.TagKey.of(net.minecraft.registry.RegistryKeys.NOISE_PARAMETERS,net.minecraft.util.Identifier.of("minecraft","a"));
        var present=temp.resolve("present");writeTagFiles(present,java.util.List.of(key));
        try(var rm=directoryResources(present);
                var empty=new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,java.util.List.of())) {
            var r=noiseRegistry();var a=r.getEntry(noiseKey("a")).orElseThrow();var b=r.getEntry(noiseKey("b")).orElseThrow();
            r.populateTags(java.util.Map.of(key,java.util.List.of(a,b)));
            var counting=new CountingResources(rm);var manager=new net.minecraft.registry.DynamicRegistryManager.ImmutableImpl(java.util.List.of(r));
            var g=graph();var c=new Minecraft121RegistryClosure(g,manager,counting);
            c.tag(ROOT,"first",key,false);c.tag(ROOT,"second",key,true);c.drain();
            var actual=g.finish();
            var tag=new Minecraft121SettingsGraph.Key(Minecraft121SettingsGraph.Kind.TAG,"minecraft:worldgen/noise","minecraft:a");
            var na=nativeNode(noiseKey("a"));var nb=nativeNode(noiseKey("b"));var ops=manager.getOps(NbtOps.INSTANCE);
            var expected=graph();
            expected.payload(tag,presentTagPayload(java.util.List.of("minecraft:a","minecraft:b")));
            expected.payload(na,net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters.CODEC.encodeStart(ops,a.value()).getOrThrow());
            expected.payload(nb,net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters.CODEC.encodeStart(ops,b.value()).getOrThrow());
            expected.expanded(expected.reference(ROOT,"first",tag,"ordinary","optional-tag"));
            expected.expanded(expected.reference(ROOT,"second",tag,"ordinary","required-tag"));
            expected.expanded(expected.reference(tag,"members/0",na,"ordinary","ordered-tag-member"));
            expected.expanded(expected.reference(tag,"members/1",nb,"ordinary","ordered-tag-member"));
            var edges=canonicalNodes(actual).edges();
            // 缺檔：optional在前、required在後。presence只讀一次；required的occurrence照樣以REQUIRED_TAG_MISSING拒（行為不變）。
            var absentReads=new CountingResources(empty);var h=graph();
            var d=new Minecraft121RegistryClosure(h,new net.minecraft.registry.DynamicRegistryManager.ImmutableImpl(java.util.List.of(noiseRegistry())),absentReads);
            d.tag(ROOT,"optional",key,false);d.tag(ROOT,"required",key,true);
            var absentFailure=assertThrows(Minecraft121SettingsGraph.Failure.class,d::drain);
            assertAll(
                    ()->assertEquals(2,edges.stream().filter(e->e.from().equals(ROOT)).count(),"ROOT的兩條occurrence邊都保留"),
                    ()->assertEquals(2,edges.stream().filter(e->e.from().equals(tag)).count(),"成員邊只產生一次（不隨occurrence倍增）"),
                    ()->assertEquals(java.util.Map.of(tagSource(key),1),counting.reads,"presence每個TAG node只讀一次RM"),
                    ()->assertArrayEquals(expected.finish(),actual,"等於獨立組出的圖"),
                    ()->assertAll("subcase=缺檔（optional在前、required在後）",
                            ()->assertEquals("REQUIRED_TAG_MISSING",absentFailure.getMessage()),
                            ()->assertEquals(java.util.Map.of(tagSource(key),1),absentReads.reads,"缺檔時presence也只讀一次"),
                            ()->rejects("GRAPH_FAILED",h::finish)));
        }
    }

    private static net.minecraft.registry.tag.TagKey<net.minecraft.block.Block> blockTagKey(String id) {
        return net.minecraft.registry.tag.TagKey.of(net.minecraft.registry.RegistryKeys.BLOCK,net.minecraft.util.Identifier.of(id));
    }
    /**
     * 測試端獨立算出、帶tool tag rule的ITEM leaf：DefaultComponents以另一個新建manager的static ops編碼（tag rule要RegistryOps才寫成
     * 「#」tag字串；plain NbtOps會改寫成Named當下的成員清單），vanilla item的RequiredFeatures直接寫成["minecraft:vanilla"]。
     */
    private static NbtCompound expectedToolItemLeaf(net.minecraft.item.Item item) {
        var leaf=new NbtCompound();leaf.putString("Contract",ITEM_LEAF_CONTRACT);
        var ops=net.minecraft.registry.DynamicRegistryManager.of(net.minecraft.registry.Registries.REGISTRIES).getOps(NbtOps.INSTANCE);
        leaf.put("DefaultComponents",net.minecraft.component.ComponentMap.CODEC.encodeStart(ops,item.getComponents()).getOrThrow());
        var features=new NbtList();features.add(NbtString.of("minecraft:vanilla"));leaf.put("RequiredFeatures",features);
        return leaf;
    }
    /** 預期圖上一條ITEM leaf的tag出邊：from為該ITEM node，scope ordinary，use required-tag（tool的tag是required，controller C8）。 */
    private static void itemTagEdge(Minecraft121SettingsGraph graph,String from,String path,String tag) {
        graph.expanded(graph.reference(itemNode(from),path,blockTagNode(tag),"ordinary","required-tag"));
    }
    @Test void itemLeafToolTagRuleRequiresTagSource() {
        // controller C8：tool的tag是required（原生parse時tag必須已在registry；vanilla的tag檔一定存在，fail closed的方向安全）。RM沒有tag檔時
        // 以REQUIRED_TAG_MISSING拒，graph失效。
        var g=graph();var c=itemClosure(g,withItemLeafRegistries());c.reference(ROOT,"pickaxe",itemKey("minecraft:iron_pickaxe"));
        rejects("REQUIRED_TAG_MISSING",c::drain);rejects("GRAPH_FAILED",g::finish);
    }
    @Test void itemLeafToolTagClosureWithoutPopulateIsVacuousLowerBound(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        // 設計§4.2 H-TAG與§4.3 T1-4：文件化的危險見證，不是正例。RM有tag檔、全域BLOCK tag未populate（JUnit）時，closure照樣閉合：TAG node
        // 是Presence=PRESENT、Members=[]，與「真的空tag」分不出來（1.21的Named沒有已載入旗標）。所以JUnit中任何帶tag的真資料閉包都只能當
        // 成員的空集合下界，不能當成員閉合的證明；production的正確性靠8B3證明context在tag binding之後才發布。成員閉合的正例見T2視窗。
        var incorrect=blockTagKey("minecraft:incorrect_for_iron_tool");var pickaxe=blockTagKey("minecraft:mineable/pickaxe");
        writeTagFiles(root,java.util.List.of(incorrect,pickaxe));
        for(var tag:java.util.List.of(incorrect,pickaxe))
            assertEquals(0,net.minecraft.registry.Registries.BLOCK.getEntryList(tag).orElseThrow().size(),"fixture前提：全域tag未populate");
        try(var rm=directoryResources(root)) {
            var g=graph();var c=new Minecraft121RegistryClosure(g,withItemLeafRegistries(),rm);
            c.reference(ROOT,"pickaxe",itemKey("minecraft:iron_pickaxe"));c.drain();
            var expected=graph();String id="minecraft:iron_pickaxe";
            expected.payload(itemNode(id),expectedToolItemLeaf(net.minecraft.item.Items.IRON_PICKAXE));
            for(String attribute:java.util.List.of("minecraft:generic.attack_damage","minecraft:generic.attack_speed"))
                expected.payload(attributeNode(attribute),expectedAttributeLeaf());
            for(var tag:java.util.List.of(incorrect,pickaxe))expected.payload(blockTagNode(tag.id().toString()),presentTagPayload(java.util.List.of()));
            expected.expanded(expected.reference(ROOT,"pickaxe",itemNode(id),"ordinary","required"));
            itemEdge(expected,id,"components/minecraft:attribute_modifiers/modifiers/0/type",attributeNode("minecraft:generic.attack_damage"));
            itemEdge(expected,id,"components/minecraft:attribute_modifiers/modifiers/1/type",attributeNode("minecraft:generic.attack_speed"));
            itemTagEdge(expected,id,"components/minecraft:tool/rules/0/blocks","minecraft:incorrect_for_iron_tool");
            itemTagEdge(expected,id,"components/minecraft:tool/rules/1/blocks","minecraft:mineable/pickaxe");
            assertArrayEquals(expected.finish(),g.finish(),"H-TAG：PRESENT且Members=[]（空集合下界，不是成員閉合的證明）");
        }
    }

    /** T2視窗前後比對的全域BLOCK tag狀態：每個既有TagKey的Named，以及每個Named.entries與每個Reference.tags欄位的物件（反射唯讀）。 */
    private record BlockTagState(java.util.Map<net.minecraft.registry.tag.TagKey<net.minecraft.block.Block>,
            net.minecraft.registry.entry.RegistryEntryList.Named<net.minecraft.block.Block>> named,java.util.IdentityHashMap<Object,Object> fields) {}
    private static BlockTagState blockTagState() throws Exception {
        var named=new java.util.LinkedHashMap<net.minecraft.registry.tag.TagKey<net.minecraft.block.Block>,
                net.minecraft.registry.entry.RegistryEntryList.Named<net.minecraft.block.Block>>();
        var fields=new java.util.IdentityHashMap<Object,Object>();
        for(var pair:(Iterable<com.mojang.datafixers.util.Pair<net.minecraft.registry.tag.TagKey<net.minecraft.block.Block>,
                net.minecraft.registry.entry.RegistryEntryList.Named<net.minecraft.block.Block>>>)net.minecraft.registry.Registries.BLOCK.streamTagsAndEntries()::iterator) {
            assertNull(named.put(pair.getFirst(),pair.getSecond()),"tag key重複："+pair.getFirst());
            fields.put(pair.getSecond(),nativeField(pair.getSecond(),"entries").get(pair.getSecond()));
        }
        for(var entry:(Iterable<net.minecraft.registry.entry.RegistryEntry.Reference<net.minecraft.block.Block>>)
                net.minecraft.registry.Registries.BLOCK.streamEntries()::iterator)fields.put(entry,nativeField(entry,"tags").get(entry));
        return new BlockTagState(named,fields);
    }
    /** P2：每個Named都沒有成員且entries是JDK的List.of()單例，每個Reference.tags是Set.of()單例。 */
    private static void requireEmptyGlobalBlockTags(BlockTagState state,String when) {
        var nonEmpty=new java.util.ArrayList<String>();
        for(var entry:state.named().entrySet())
            if(state.fields().get(entry.getValue())!=java.util.List.of()||entry.getValue().size()!=0)nonEmpty.add("#"+entry.getKey().id());
        long tagged=state.fields().entrySet().stream().filter(e->e.getKey() instanceof net.minecraft.registry.entry.RegistryEntry.Reference<?>
                &&e.getValue()!=java.util.Set.of()).count();
        assertTrue(nonEmpty.isEmpty()&&tagged==0,when+"：全域BLOCK tag須全部為空（每個Named.entries與每個Reference.tags都是JDK的空集合單例）；"
                +"nonEmptyTags="+nonEmpty+" taggedReferences="+tagged+"。這表示前序測試留下了全域tag狀態，T2不得在此狀態下populate"
                +"（設計§4.3 T2前提P2；setup失敗，不是RED，改用T3）");
    }
    /** P3：單執行緒（build.gradle的test沒有平行設定、repo沒有junit-platform.properties），且沒有仍在執行的worldgen worker（設計審查M7）。 */
    private static void requireNoConcurrentWorldgen() {
        var busy=new java.util.ArrayList<String>();
        for(var thread:Thread.getAllStackTraces().keySet()) {
            if(thread==Thread.currentThread()||!thread.isAlive())continue;
            String name=thread.getName();
            if(name.startsWith("H6TemplateCache-")||name.startsWith("Worker-Main-")&&thread.getState()==Thread.State.RUNNABLE)
                busy.add(name+"("+thread.getState()+")");
        }
        assertEquals(java.util.List.of(),busy,"T2前提P3：先前測試不得留下仍在執行的worldgen worker（設計審查M7；setup失敗，不是RED）");
    }
    @FunctionalInterface private interface WindowBody<T> {T run() throws Exception;}
    /**
     * D1b-3設計§4.3 T2（controller C6，設計審查M7）：可證明還原的全域BLOCK tag populate視窗。宿主是本類（Canon）：LeafTest的類別契約是
     * 「不populate tag」，維持不變。條件：
     * <ul>
     * <li>P1：要populate的TagKey都已在全域BLOCK registry（只用既有key：populateTags對不存在的key會以computeIfAbsent新增Named）。</li>
     * <li>P2：開始前全部BLOCK tag為空：每個Named.entries是JDK的List.of()單例、每個Reference.tags是Set.of()單例（反射唯讀）。</li>
     * <li>P3：單執行緒，且沒有仍在執行的worldgen worker（requireNoConcurrentWorldgen）。</li>
     * <li>body只做closure的drain／finish：不建立ItemStack、不呼叫isIn（tool item沒有food，不會解碼using_converts_to的ItemStack）。</li>
     * <li>finally一律呼叫clearTags()及後置斷言，body失敗也執行；保留primary並附加suppressed錯誤。斷言：key集合與每個key的Named都與快照相同（assertSame），每個Named.entries與
     * Reference.tags都回到快照中的同一個JDK空集合單例（javap：clearTags以copyOf(List.of())與setTags(Set.of())寫回，JDK的List.copyOf／
     * Set.copyOf對空的不可變集合回傳單例本身）。</li>
     * </ul>
     * P1、P2、P3任一不成立都是setup失敗（不是RED，也不跳過）。唯一殘留：populateTags把tagToEntryList換成內容相同的新IdentityHashMap
     * （clearTags不換回）。只有依賴它的迭代次序（streamTags／streamTagsAndEntries）或以反射讀map物件才觀察得到；src/main、src/test、
     * src/testmod都沒有這種使用者（populateTags／clearTags／streamTags只出現在本類，且其他呼叫都是對局部registry），Fabric 0.102.0的
     * mixin也不以populateTags／clearTags為目標（設計§4.1）。
     */
    private static <T> T inPopulatedBlockTagWindow(java.util.Map<net.minecraft.registry.tag.TagKey<net.minecraft.block.Block>,
            java.util.List<net.minecraft.registry.entry.RegistryEntry<net.minecraft.block.Block>>> tags,WindowBody<T> body) throws Exception {
        requireNoConcurrentWorldgen();
        var before=blockTagState();
        for(var key:tags.keySet())assertTrue(before.named().containsKey(key),"T2前提P1：TagKey "+key.id()+"不在全域BLOCK registry；只能populate既有key"
                +"（populateTags以computeIfAbsent建立不存在的key，會留下新的Named；setup失敗，不是RED）");
        requireEmptyGlobalBlockTags(before,"T2前提P2");
        return withTagRestoration(() -> {
            net.minecraft.registry.Registries.BLOCK.populateTags(tags);
            return body.run();
        }, () -> {net.minecraft.registry.Registries.BLOCK.clearTags(); return null;}, () -> {
        var after=blockTagState();
        assertAll("T2後置斷言（finally內）",
                ()->assertEquals(before.named().keySet(),after.named().keySet(),"key集合與快照相同"),
                ()->{for(var e:before.named().entrySet())assertSame(e.getValue(),after.named().get(e.getKey()),"#"+e.getKey().id()+"的Named與快照是同一物件");},
                ()->assertEquals(before.fields().size(),after.fields().size(),"Named與Reference的數量不變"),
                ()->{long changed=before.fields().entrySet().stream().filter(e->after.fields().get(e.getKey())!=e.getValue()).count();
                    assertEquals(0,changed,"每個Named.entries與Reference.tags都回到快照中的同一物件");},
                ()->requireEmptyGlobalBlockTags(after,"T2後置斷言"));
            return null;
        });
    }
    /** 共用還原控制流；局部 callback 可驗失敗路徑，不修改全域 registry。 */
    private static <T> T withTagRestoration(WindowBody<T> body, WindowBody<?> cleanup, WindowBody<?> restoration) throws Exception {
        Throwable primary=null;
        try { return body.run(); }
        catch(Exception | Error failure) {primary=failure; throw failure;}
        finally {
            Throwable failure=primary;
            try {cleanup.run();} catch(Exception | Error secondary) {
                if(failure==null)failure=secondary; else if(failure!=secondary)failure.addSuppressed(secondary);
            }
            try {restoration.run();} catch(Exception | Error secondary) {
                if(failure==null)failure=secondary; else if(failure!=secondary)failure.addSuppressed(secondary);
            }
            if(primary==null&&failure!=null) {
                if(failure instanceof Exception exception)throw exception;
                throw (Error)failure;
            }
        }
    }
    @Test void tagWindowBodyFailureStillChecksRestoration() throws Exception {
        var primary=new IllegalStateException("body");
        var calls=new java.util.ArrayList<String>();
        assertSame(primary,assertThrows(IllegalStateException.class,()->withTagRestoration(()->{throw primary;},
                ()->{calls.add("cleanup");return null;},()->{calls.add("assertion");return null;})));
        assertEquals(java.util.List.of("cleanup","assertion"),calls);
        var before=blockTagState();
        assertSame(primary,assertThrows(IllegalStateException.class,()->inPopulatedBlockTagWindow(
                blockTagMembers(java.util.Map.of("minecraft:mineable/pickaxe",java.util.List.of("minecraft:stone"))),()->{throw primary;})));
        requireEmptyGlobalBlockTags(blockTagState(),"body失敗後仍還原");
        assertEquals(before.named().keySet(),blockTagState().named().keySet());
    }
    @Test void tagWindowRetainsPrimaryAndSuppressesCleanupAndAssertionFailures() {
        var primary=new IllegalStateException("body"); var cleanup=new IllegalArgumentException("cleanup"); var restoration=new AssertionError("restoration");
        var actual=assertThrows(IllegalStateException.class,()->withTagRestoration(()->{throw primary;},
                ()->{throw cleanup;},()->{throw restoration;}));
        assertSame(primary,actual); assertArrayEquals(new Throwable[]{cleanup,restoration},actual.getSuppressed());
        assertSame(restoration,assertThrows(AssertionError.class,()->withTagRestoration(()->null,()->null,()->{throw restoration;})));
    }
    /** 依id組出populate的成員（全域BLOCK的Reference，依給定次序）。 */
    private static java.util.Map<net.minecraft.registry.tag.TagKey<net.minecraft.block.Block>,
            java.util.List<net.minecraft.registry.entry.RegistryEntry<net.minecraft.block.Block>>> blockTagMembers(java.util.Map<String,java.util.List<String>> members) {
        var tags=new java.util.LinkedHashMap<net.minecraft.registry.tag.TagKey<net.minecraft.block.Block>,
                java.util.List<net.minecraft.registry.entry.RegistryEntry<net.minecraft.block.Block>>>();
        for(var e:members.entrySet()) {
            var entries=new java.util.ArrayList<net.minecraft.registry.entry.RegistryEntry<net.minecraft.block.Block>>();
            for(String id:e.getValue())entries.add(net.minecraft.registry.Registries.BLOCK.getEntry(blockKey(id)).orElseThrow());
            tags.put(blockTagKey(e.getKey()),java.util.List.copyOf(entries));
        }
        return tags;
    }
    private static final java.util.List<String> IRON_TOOLS=java.util.List.of("minecraft:iron_pickaxe","minecraft:iron_axe");
    /** iron_pickaxe與iron_axe各一條ROOT引用的closure（RM只提供presence）。 */
    private static byte[] closeIronTools(net.minecraft.resource.ResourceManager resources) {
        var g=graph();var c=new Minecraft121RegistryClosure(g,withItemLeafRegistries(),resources);
        for(String id:IRON_TOOLS)c.reference(ROOT,id,itemKey(id));
        c.drain();return g.finish();
    }
    /** closeIronTools的預期圖（測試端獨立組出）：members是三個tag依原生次序的成員id。 */
    private static byte[] expectedIronToolsGraph(java.util.Map<String,java.util.List<String>> members) {
        var tags=java.util.Map.of("minecraft:iron_pickaxe",java.util.List.of("minecraft:incorrect_for_iron_tool","minecraft:mineable/pickaxe"),
                "minecraft:iron_axe",java.util.List.of("minecraft:incorrect_for_iron_tool","minecraft:mineable/axe"));
        var expected=graph();
        for(String id:IRON_TOOLS)expected.payload(itemNode(id),expectedToolItemLeaf(net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of(id))));
        for(String attribute:java.util.List.of("minecraft:generic.attack_damage","minecraft:generic.attack_speed"))expected.payload(attributeNode(attribute),expectedAttributeLeaf());
        for(var e:members.entrySet()) {
            expected.payload(blockTagNode(e.getKey()),presentTagPayload(e.getValue()));
            for(String block:e.getValue())expected.payload(blockNode(block),expectedBlockLeaf(net.minecraft.registry.Registries.BLOCK.get(net.minecraft.util.Identifier.of(block))));
        }
        String modifiers="components/minecraft:attribute_modifiers/modifiers/",rules="components/minecraft:tool/rules/";
        for(String id:IRON_TOOLS) {
            expected.expanded(expected.reference(ROOT,id,itemNode(id),"ordinary","required"));
            itemEdge(expected,id,modifiers+"0/type",attributeNode("minecraft:generic.attack_damage"));
            itemEdge(expected,id,modifiers+"1/type",attributeNode("minecraft:generic.attack_speed"));
            for(int i=0;i<2;i++)itemTagEdge(expected,id,rules+i+"/blocks",tags.get(id).get(i));
        }
        for(var e:members.entrySet())for(int i=0;i<e.getValue().size();i++)
            expected.expanded(expected.reference(blockTagNode(e.getKey()),"members/"+i,blockNode(e.getValue().get(i)),"ordinary","ordered-tag-member"));
        return expected.finish();
    }
    @Test void toolTagMembersCloseInNativeOrderInsidePopulateWindow(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        // 設計§3.1的3c列與§4.3 T2（controller C6）：可還原的全域populate視窗內的端到端正例。iron_pickaxe與iron_axe共用
        // #incorrect_for_iron_tool：TAG node單次展開時，它的成員邊只有一份（不隨兩條occurrence倍增）。BLOCK tag的成員依populate的原生次序
        // 成為TAG payload的Members與members/i邊，指向各自的BLOCK leaf；換次序則bytes改變。預期圖由測試端獨立組出（ITEM payload以另一個
        // 新建manager的static ops編碼，BLOCK與ATTRIBUTE leaf寫成字面值），在視窗外先算好。視窗外先以同一條closure路徑暖機一次（不populate，
        // 結果不斷言；設計§4.3 T2時序1）。RM的tag檔內容是空的values，成員只由populate決定（H-TAG：closure信任registry，不讀JSON）。
        String incorrect="minecraft:incorrect_for_iron_tool",pickaxe="minecraft:mineable/pickaxe",axe="minecraft:mineable/axe";
        writeTagFiles(root,java.util.List.of(blockTagKey(incorrect),blockTagKey(pickaxe),blockTagKey(axe)));
        var orderA=new java.util.LinkedHashMap<String,java.util.List<String>>();
        orderA.put(incorrect,java.util.List.of("minecraft:obsidian","minecraft:diamond_ore"));
        orderA.put(pickaxe,java.util.List.of("minecraft:stone","minecraft:granite"));orderA.put(axe,java.util.List.of("minecraft:oak_log"));
        var orderB=new java.util.LinkedHashMap<String,java.util.List<String>>();
        for(var e:orderA.entrySet())orderB.put(e.getKey(),e.getValue().reversed());
        try(var rm=directoryResources(root)) {
            closeIronTools(rm);
            var expectedA=expectedIronToolsGraph(orderA);var expectedB=expectedIronToolsGraph(orderB);
            assertFalse(Arrays.equals(expectedA,expectedB),"fixture前提：兩種次序的預期bytes不同");
            byte[] a=inPopulatedBlockTagWindow(blockTagMembers(orderA),()->closeIronTools(rm));
            byte[] b=inPopulatedBlockTagWindow(blockTagMembers(orderB),()->closeIronTools(rm));
            var edges=canonicalNodes(a).edges();
            assertAll(
                    ()->assertArrayEquals(expectedA,a,"次序A：成員依populate次序成為BLOCK leaf，等於獨立組出的圖"),
                    ()->assertArrayEquals(expectedB,b,"次序B（逆序）：等於獨立組出的圖"),
                    ()->assertFalse(Arrays.equals(a,b),"換次序則bytes改變"),
                    ()->assertEquals(2,edges.stream().filter(e->e.target().equals(blockTagNode(incorrect))).count(),"兩把工具各一條指向共用tag的邊"),
                    ()->assertEquals(2,edges.stream().filter(e->e.from().equals(blockTagNode(incorrect))).count(),"共用tag的成員邊只有一份"));
        }
    }
    @Test void toolTagClosureWithVanillaMembersCostDiagnostic() throws Exception {
        // 設計§6.3：「3c的T2視窗內可以另量一次含tag成員的值。只作診斷，不斷言。」不gating：closure的Failure只記碼，不斷言數量或時間，
        // 也不用Assumptions跳過；只有T2視窗本身的前置與還原斷言會失敗。對全部帶tool tag rule的minecraft item（測試端以getTagKey選出），
        // 先在視窗外量一次未populate的下界（H-TAG：Members=[]），再在視窗內populate這些item用到的既有tag key（成員以TagGroupLoader從vanilla
        // 預設資料包解出，原生次序），量冷暖兩輪。occurrenceWeightedMemberEdges是「每條ITEM→TAG occurrence都展開一次」時的成員邊數
        // （Σ該occurrence指向的tag的成員數），對照實際的tagMemberEdges（每個TAG node只展開一次）。
        var items=new java.util.ArrayList<net.minecraft.registry.RegistryKey<net.minecraft.item.Item>>();
        var used=new java.util.TreeMap<String,net.minecraft.registry.tag.TagKey<net.minecraft.block.Block>>();
        for(var entry:(Iterable<net.minecraft.registry.entry.RegistryEntry.Reference<net.minecraft.item.Item>>)net.minecraft.registry.Registries.ITEM.streamEntries()::iterator) {
            if(!entry.registryKey().getValue().getNamespace().equals("minecraft"))continue;
            var tool=entry.value().getComponents().get(net.minecraft.component.DataComponentTypes.TOOL);
            if(tool==null)continue;boolean tagged=false;
            for(var rule:tool.rules())if(rule.blocks().getTagKey().isPresent()){tagged=true;var tag=rule.blocks().getTagKey().get();used.put(tag.id().toString(),tag);}
            if(tagged)items.add(entry.registryKey());
        }
        try(var rm=new net.minecraft.resource.LifecycledResourceManagerImpl(net.minecraft.resource.ResourceType.SERVER_DATA,
                java.util.List.of(net.minecraft.resource.VanillaDataPackProvider.createDefaultPack()))) {
            var loader=new net.minecraft.registry.tag.TagGroupLoader<net.minecraft.registry.entry.RegistryEntry<net.minecraft.block.Block>>(
                    id->net.minecraft.registry.Registries.BLOCK.getEntry(net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.BLOCK,id)).map(x->x),
                    net.minecraft.registry.RegistryKeys.getTagPath(net.minecraft.registry.RegistryKeys.BLOCK));
            var loaded=loader.load(rm);
            var populate=new java.util.LinkedHashMap<net.minecraft.registry.tag.TagKey<net.minecraft.block.Block>,
                    java.util.List<net.minecraft.registry.entry.RegistryEntry<net.minecraft.block.Block>>>();
            var memberCounts=new java.util.TreeMap<String,Integer>();
            for(var tag:used.values()) {
                var members=java.util.Objects.requireNonNull(loaded.get(tag.id()),"vanilla資料包沒有tag "+tag.id());
                populate.put(tag,java.util.List.copyOf(members));memberCounts.put("#"+tag.id(),members.size());
            }
            java.util.function.Function<String,String> measure=pass->{
                String code="ACCEPTED";byte[] finished=null;long start=System.nanoTime();
                try {
                    var g=graph();var c=new Minecraft121RegistryClosure(g,withItemLeafRegistries(),rm);
                    for(int i=0;i<items.size();i++)c.reference(ROOT,"items/"+i,items.get(i));
                    c.drain();finished=g.finish();
                } catch(Minecraft121SettingsGraph.Failure failure){code=failure.getMessage();}
                long elapsed=System.nanoTime()-start;
                String stats="nodes=NA edges=NA";
                if(finished!=null) {
                    var canonical=canonicalNodes(finished);var outFromTag=new java.util.HashMap<Minecraft121SettingsGraph.Key,Integer>();
                    for(var e:canonical.edges())if(e.from().kind()==Minecraft121SettingsGraph.Kind.TAG)outFromTag.merge(e.from(),1,Integer::sum);
                    long itemToTag=0,weighted=0;
                    for(var e:canonical.edges())if(e.from().kind()==Minecraft121SettingsGraph.Kind.REGISTRY&&e.target().kind()==Minecraft121SettingsGraph.Kind.TAG){
                        itemToTag++;weighted+=outFromTag.getOrDefault(e.target(),0);}
                    long blocks=canonical.nodes().keySet().stream().filter(k->k.kind()==Minecraft121SettingsGraph.Kind.REGISTRY&&k.registry().equals("minecraft:block")).count();
                    long tagNodes=canonical.nodes().keySet().stream().filter(k->k.kind()==Minecraft121SettingsGraph.Kind.TAG).count();
                    stats="nodes="+canonical.nodes().size()+" edges="+canonical.edges().size()+" tagNodes="+tagNodes+" itemToTagEdges="+itemToTag
                            +" tagMemberEdges="+outFromTag.values().stream().mapToInt(Integer::intValue).sum()+" occurrenceWeightedMemberEdges="+weighted
                            +" blockNodes="+blocks+" canonicalBytes="+finished.length;
                }
                return "D1B3C_TOOL_TAG_CLOSURE_COST pass="+pass+" items="+items.size()+" usedTags="+used.size()+" "+stats+" result="+code+" ns="+elapsed;
            };
            System.out.println(measure.apply("unpopulated-lower-bound"));
            var lines=inPopulatedBlockTagWindow(populate,()->java.util.List.of(measure.apply("populated-cold"),measure.apply("populated-warm")));
            lines.forEach(System.out::println);
            System.out.println("D1B3C_TOOL_TAG_MEMBERS "+memberCounts+" total="+memberCounts.values().stream().mapToInt(Integer::intValue).sum()
                    +" source=vanilla-default-pack-TagGroupLoader");
        }
    }

}
