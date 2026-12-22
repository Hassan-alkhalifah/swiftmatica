package swiftmatica.mesh;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import org.junit.jupiter.api.Test;

/** Read the installed bytecode without loading or initializing any game classes. */
class MeshTargetsTest {
    private static final String LITE = "fi/dy/masa/litematica/";
    private static final String SCHEMATIC = LITE + "render/schematic/";
    private static final String POS = "Lnet/minecraft/core/BlockPos;";
    private static final String STATE = "Lnet/minecraft/world/level/block/state/BlockState;";
    private static final String FLUID = "Lnet/minecraft/world/level/material/FluidState;";
    private static final String VIEW = "Lnet/minecraft/client/renderer/block/BlockAndTintGetter;";

    private static ClassModel read(String owner) throws IOException {
        try (var stream = MeshTargetsTest.class.getResourceAsStream("/" + owner + ".class")) {
            assertNotNull(stream, owner);
            return ClassFile.of().parse(stream.readAllBytes());
        }
    }

    private static MethodModel target(ClassModel owner, String name, String signature) {
        var matches = owner.methods().stream().filter(m -> m.methodName().equalsString(name)).toList();
        assertEquals(1, matches.size(), owner.thisClass().asInternalName() + "." + name);
        MethodModel method = matches.getFirst();
        assertEquals(signature, method.methodType().stringValue(), name);
        return method;
    }

    private static void calls(MethodModel method, int count, String owner, String name, String signature) {
        long matches = method.code().orElseThrow().elementStream()
                .filter(InvokeInstruction.class::isInstance)
                .map(InvokeInstruction.class::cast)
                .filter(i -> i.owner().asInternalName().equals(owner) && i.name().equalsString(name)
                        && i.type().equalsString(signature)).count();
        assertEquals(count, matches, method.methodName().stringValue() + " -> " + owner + "." + name);
    }

    @Test
    void workerEntryPointsDoNotReachForLiveServicesDirectly() throws IOException {
        for (String name : new String[] {"ColumnBuilder", "OverlayBuilder", "ColumnMesh"}) {
            for (var method : read(SCHEMATIC + name).methods()) {
                if (name.equals("ColumnMesh") && method.methodName().equalsString("retry")) continue;
                for (var instruction : method.code().orElseThrow()) {
                    String owner = switch (instruction) {
                        case InvokeInstruction call -> call.owner().asInternalName();
                        case FieldInstruction field -> field.owner().asInternalName();
                        default -> "";
                    };
                    boolean forbidden = owner.equals("net/minecraft/client/Minecraft")
                            || owner.startsWith("com/mojang/blaze3d/systems/")
                            || owner.startsWith("com/mojang/renderpearl/api/")
                            || owner.startsWith("net/minecraft/util/profiling/")
                            || owner.startsWith(LITE + "config/")
                            || owner.equals(LITE + "data/DataManager")
                            || owner.equals(SCHEMATIC + "block/BlockModelCacheSchematic")
                            || owner.startsWith(SCHEMATIC + "upload/")
                            || owner.equals(SCHEMATIC + "ColumnUpload");
                    assertFalse(forbidden, name + "." + method.methodName().stringValue() + " -> " + owner);
                }
            }
        }
    }

    @Test
    void dispatcherAndInvalidationHooks() throws IOException {
        var dispatcher = read(SCHEMATIC + "ChunkRenderDispatcherLitematica");
        String request = "(L" + SCHEMATIC + "ChunkRendererSchematicVbo;)Z";
        target(dispatcher, "updateChunkNow", request);
        target(dispatcher, "updateChunkLater", request);
        target(dispatcher, "updateTransparencyLater", request);
        target(dispatcher, "runChunkUploads", "(J)Z");
        target(dispatcher, "hasChunkUpdates", "()Z");
        target(dispatcher, "clearChunkUpdates", "()V");
        target(dispatcher, "stopWorkerThreads", "()V");
        var renderer = read(SCHEMATIC + "ChunkRendererSchematicVbo");
        target(renderer, "setNeedsUpdate", "(Z)V");
        target(renderer, "clear", "()V");
        calls(target(renderer, "setPosition", "(III)V"), 1, SCHEMATIC + "ChunkRendererSchematicVbo", "clear", "()V");
        target(read(SCHEMATIC + "ChunkRenderDispatcherSchematic"), "scheduleChunkRender", "(IIZ)V");
        target(read(SCHEMATIC + "block/BlockModelCacheSchematic"), "onReloadResources", "()V");
        var levelChunk = read("net/minecraft/world/level/chunk/LevelChunk");
        target(levelChunk, "setBlockState", "(" + POS + STATE + "I)" + STATE);
        target(levelChunk, "replaceWithPacketData", "(IILnet/minecraft/network/protocol/game/ClientboundLevelChunkPacketData;)V");
        target(read(LITE + "world/ChunkSchematic"), "setBlockState", "(" + POS + STATE + "I)" + STATE);
    }

    @Test
    void onlyShulkerShapeQueriesCanUseTheMissingEntityPath() throws IOException {
        String blocks = "net/minecraft/world/level/block/";
        String getter = "net/minecraft/world/level/BlockGetter";
        String entity = "(" + POS + ")L" + blocks + "entity/BlockEntity;";
        String shape = "Lnet/minecraft/world/phys/shapes/VoxelShape;";
        String query = "(" + STATE + "L" + getter + ";" + POS
                + "Lnet/minecraft/world/phys/shapes/CollisionContext;)" + shape;
        var shulker = target(read(blocks + "ShulkerBoxBlock"), "getShape", query);
        calls(shulker, 1, getter, "getBlockEntity", entity);
        calls(shulker, 1, "net/minecraft/world/phys/shapes/Shapes", "block", "()" + shape);

        String moving = blocks + "piston/MovingPistonBlock";
        var piston = read(moving);
        String lookup = "(L" + getter + ";" + POS + ")L" + blocks + "piston/PistonMovingBlockEntity;";
        calls(target(piston, "getCollisionShape", query), 1, moving, "getBlockEntity", lookup);
        calls(target(piston, "getBlockEntity", lookup), 1, getter, "getBlockEntity", entity);

        var frozen = target(read(SCHEMATIC + "FrozenRegion"), "getBlockEntity", entity);
        var tests = frozen.code().orElseThrow().elementStream().filter(TypeCheckInstruction.class::isInstance)
                .map(TypeCheckInstruction.class::cast).map(i -> i.type().asInternalName()).toList();
        assertEquals(java.util.List.of(blocks + "ShulkerBoxBlock"), tests);
        calls(frozen, 1, "java/lang/UnsupportedOperationException", "<init>", "(Ljava/lang/String;)V");
    }

    @Test
    void columnMapMutations() throws IOException {
        var manager = read(LITE + "world/ChunkManagerSchematic");
        String map = "java/util/concurrent/ConcurrentHashMap";
        String put = "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;";
        calls(target(manager, "loadChunk", "(II)V"), 1, map, "put", put);
        calls(target(manager, "replaceChunk", "(IIL" + LITE + "world/ChunkSchematic;)Z"), 1, map, "put", put);
        calls(target(manager, "unloadChunk", "(II)V"), 1, map, "remove", "(Ljava/lang/Object;)Ljava/lang/Object;");
    }

    @Test
    void fluidSnapshotRedirectsCoverBothFacesAndTheTintSource() throws IOException {
        var fluids = read(SCHEMATIC + "block/FluidModelRendererSchematic");
        var top = target(fluids, "shouldRenderTopFace", "(" + FLUID + POS + FLUID + ")Z");
        var bottom = target(fluids, "shouldRenderBottomFace", "(" + FLUID + STATE + POS + FLUID + STATE + ")Z");
        for (var face : new MethodModel[] {top, bottom}) {
            calls(face, 1, LITE + "data/DataManager", "getRenderLayerRange", "()Lfi/dy/masa/malilib/util/position/LayerRange;");
            calls(face, 2, "fi/dy/masa/malilib/config/options/ConfigBooleanHotkeyed", "getBooleanValue", "()Z");
        }
        var draw = target(fluids, "tesselateSchematic", "(" + VIEW + POS
                + "L" + SCHEMATIC + "block/IFluidOutputSchematic;" + STATE + FLUID + ")V");
        calls(draw, 1, "net/minecraft/client/color/block/BlockTintSource", "colorInWorld", "(" + STATE + VIEW + POS + ")I");
    }

    @Test
    void privateFieldsBehindTheAccessors() throws IOException {
        var cache = read(SCHEMATIC + "cache/ChunkCacheSchematic");
        field(cache, "chunkStartX", "I");
        field(cache, "chunkStartZ", "I");
        field(cache, "chunkArray", "[[Lnet/minecraft/world/level/chunk/LevelChunk;");
        field(read(SCHEMATIC + "upload/ChunkRenderGpuDispatcher"), "uploaders", "Ljava/util/concurrent/ConcurrentHashMap;");
        field(read("net/minecraft/client/renderer/rendertype/RenderType"), "nonOitPipeline",
                "Lcom/mojang/blaze3d/pipeline/RenderPipeline;");
    }

    /** One call per frame fills the queue, so emptying it at the start of that call only drops frames never drawn. */
    @Test
    void overlayQueueIsFilledInOnePlace() throws IOException {
        String queue = "java/util/concurrent/LinkedBlockingQueue";
        var draw = read(SCHEMATIC + "ChunkRenderBatchDrawSimple");
        field(draw, "overlayQueue", "L" + queue + ";");
        target(draw, "extractLoadedChunks", "(L" + LITE + "render/IWorldSchematicRenderer;Ljava/util/List;Lorg/joml/Matrix4fc;DDD)I");
        long callers = read(SCHEMATIC + "WorldRendererSchematic").methods().stream()
                .filter(m -> m.code().isPresent() && m.code().get().elementStream().anyMatch(i -> i instanceof InvokeInstruction call
                        && call.name().equalsString("extractLoadedChunks"))).count();
        assertEquals(1, callers);
    }

    private static void field(ClassModel owner, String name, String type) {
        assertTrue(owner.fields().stream().anyMatch(f -> f.fieldName().equalsString(name) && f.fieldType().equalsString(type)),
                owner.thisClass().asInternalName() + "." + name);
    }

    @Test
    void entityVisibilityAndRendererMembership() throws IOException {
        var world = read(SCHEMATIC + "WorldRendererSchematic");
        assertTrue(world.fields().stream().anyMatch(f -> f.fieldName().equalsString("chunkRendererDispatcher")
                && f.fieldType().equalsString("L" + SCHEMATIC + "ChunkRenderDispatcherSchematic;")));
        var prepare = target(world, "prepareBlockEntities", "(Lnet/minecraft/client/Camera;"
                + "Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/renderer/state/level/LevelRenderState;"
                + "Lcom/mojang/blaze3d/vertex/PoseStack;FLnet/minecraft/util/profiling/ProfilerFiller;)V");
        calls(prepare, 1, LITE + "world/ChunkSchematic", "isEmpty", "()Z");
        calls(prepare, 1, SCHEMATIC + "ChunkRenderDataSchematic", "getTimeBuilt", "()J");
    }
}
