package blackbox.agent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Fields and methods of the game under the names of biny. */
final class Access {
    final Field mcWorld, mcPlayer, mcScreen, mcPaused, mcTimer, ticksThisFrame;
    final Method windowActive;
    final Class<?> playerType, livingType, chunkCache;

    final Field[] corners = new Field[6];
    final Method stretch, getEntityCollisions, isPosLoaded, blockAt, translationKey;
    final Field allBlocks;

    final Field id, x, y, z, vx, vy, vz, yaw, pitch, fall, wet, air, fire, onGround, hitWall, vehicle, dead, box, minY;
    final Method onLadder, getId;
    final Field health, jumping, bodyYaw, hurtTime, deathTime, inventory, dimensionId, input, forward, sideways, sneaking, slot, itemId;
    final Method selected;

    final Field entities, globalEntities, rain, thunder, darkness, flash, difficulty, dimension, dimensionNumber, chunkSource;
    final Method getTime, getSeed;
    final Field chunks, chunkX, chunkZ, chunkBlocks, chunkMeta, nibbles;
    final Method blockId, blockMeta;

    Access(Names n) throws ReflectiveOperationException {
        mcWorld = n.field("Minecraft", "world");
        mcPlayer = n.field("Minecraft", "player");
        mcScreen = n.field("Minecraft", "currentScreen");
        mcPaused = n.field("Minecraft", "paused");
        mcTimer = n.field("Minecraft", "timer");
        ticksThisFrame = n.field("Timer", "ticksThisFrame");
        windowActive = Class.forName("org.lwjgl.opengl.Display").getMethod("isActive");
        playerType = n.type("PlayerEntity");
        livingType = n.type("LivingEntity");
        chunkCache = n.type("ChunkCache");

        id = n.field("Entity", "id");
        x = n.field("Entity", "x");
        y = n.field("Entity", "y");
        z = n.field("Entity", "z");
        vx = n.field("Entity", "velocityX");
        vy = n.field("Entity", "velocityY");
        vz = n.field("Entity", "velocityZ");
        yaw = n.field("Entity", "yaw");
        pitch = n.field("Entity", "pitch");
        fall = n.field("Entity", "fallDistance");
        wet = n.field("Entity", "submergedInWater");
        air = n.field("Entity", "air");
        fire = n.field("Entity", "fireTicks");
        onGround = n.field("Entity", "onGround");
        hitWall = n.field("Entity", "horizontalCollision");
        vehicle = n.field("Entity", "vehicle");
        dead = n.field("Entity", "dead");
        box = n.field("Entity", "boundingBox");
        String[] sides = {"minX", "minY", "minZ", "maxX", "maxY", "maxZ"};
        for (int i = 0; i < 6; i++) corners[i] = n.field("Box", sides[i]);
        minY = corners[1];
        stretch = n.call("Box", "stretch", "double", "double", "double");
        getEntityCollisions = n.call("World", "getEntityCollisions", "Entity", "Box");
        isPosLoaded = n.call("World", "isPosLoaded", "int", "int", "int");
        blockAt = n.call("World", "getBlockId", "int", "int", "int");
        allBlocks = n.field("Block", "BLOCKS");
        translationKey = n.call("Block", "getTranslationKey");
        onLadder = n.call("LivingEntity", "isOnLadder");
        getId = n.call("EntityRegistry", "getId", "Entity");
        health = n.field("LivingEntity", "health");
        jumping = n.field("LivingEntity", "jumping");
        bodyYaw = n.field("LivingEntity", "bodyYaw");
        hurtTime = n.field("LivingEntity", "hurtTime");
        deathTime = n.field("LivingEntity", "deathTime");
        inventory = n.field("PlayerEntity", "inventory");
        dimensionId = n.field("PlayerEntity", "dimensionId");
        input = n.field("ClientPlayerEntity", "input");
        forward = n.field("net/minecraft/client/input/Input", "movementForward");
        sideways = n.field("net/minecraft/client/input/Input", "movementSideways");
        sneaking = n.field("net/minecraft/client/input/Input", "sneaking");
        slot = n.field("PlayerInventory", "selectedSlot");
        selected = n.call("PlayerInventory", "getSelectedItem");
        itemId = n.field("ItemStack", "itemId");

        entities = n.field("World", "entities");
        globalEntities = n.field("World", "globalEntities");
        rain = n.field("World", "rainGradient");
        thunder = n.field("World", "thunderGradient");
        darkness = n.field("World", "ambientDarkness");
        flash = n.field("World", "lightningTicksLeft");
        difficulty = n.field("World", "difficulty");
        dimension = n.field("World", "dimension");
        dimensionNumber = n.field("Dimension", "id");
        chunkSource = n.field("World", "chunkSource");
        getTime = n.call("World", "getTime");
        getSeed = n.call("World", "getSeed");

        chunks = n.field("ChunkCache", "chunks");
        chunkX = n.field("Chunk", "x");
        chunkZ = n.field("Chunk", "z");
        chunkBlocks = n.field("Chunk", "blocks");
        chunkMeta = n.field("Chunk", "meta");
        nibbles = n.field("ChunkNibbleArray", "bytes");
        blockId = n.call("Chunk", "getBlockId", "int", "int", "int");
        blockMeta = n.call("Chunk", "getBlockMeta", "int", "int", "int");
    }
}
