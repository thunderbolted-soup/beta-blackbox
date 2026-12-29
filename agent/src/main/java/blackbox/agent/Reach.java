package blackbox.agent;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** What the scenario needs of the game, under the names of biny. The plain game and the modded one both have it. */
final class Reach {
    final Field mcWorld, mcPlayer, mcScreen, mcInteraction, mcOptions, ticksThisFrame, partialTick;
    final Method startGame, setScreen, scheduleStop, setWorld;
    final Class<?> titleScreen, playerType, livingType;
    final Constructor<?> newInteraction, newStack;
    final Field fps, view, difficulty;

    final Field nextId, id, x, y, z, vx, vy, vz, yaw, pitch, yawBefore, pitchBefore, fall, fire, air, onGround, dead, health, inventory, slots;
    final Method markDead, setPosition, setAngles, create, spawn;
    final Field entities, random, monsters, animals, chunkSource, chunks, chunkX, chunkZ;
    final Method setTime, getTime, setBlock, blockId, blockMeta, saveWorld;

    Reach(Names n) throws ReflectiveOperationException {
        mcWorld = n.field("Minecraft", "world");
        mcPlayer = n.field("Minecraft", "player");
        mcScreen = n.field("Minecraft", "currentScreen");
        mcInteraction = n.field("Minecraft", "interactionManager");
        mcOptions = n.field("Minecraft", "options");
        ticksThisFrame = n.field("Timer", "ticksThisFrame");
        partialTick = n.field("Timer", "partialTick");
        startGame = n.call("Minecraft", "startGame", "String", "String", "long");
        setScreen = n.call("Minecraft", "setScreen", "Screen");
        scheduleStop = n.call("Minecraft", "scheduleStop");
        setWorld = n.call("Minecraft", "setWorld", "World");
        titleScreen = n.type("TitleScreen");
        playerType = n.type("PlayerEntity");
        livingType = n.type("LivingEntity");
        newInteraction = n.type("SingleplayerInteractionManager").getDeclaredConstructor(n.type("Minecraft"));
        newInteraction.setAccessible(true);
        newStack = n.type("ItemStack").getDeclaredConstructor(int.class, int.class, int.class);
        newStack.setAccessible(true);
        fps = n.field("GameOptions", "fpsLimit");
        view = n.field("GameOptions", "viewDistance");
        difficulty = n.field("GameOptions", "difficulty");

        nextId = n.field("Entity", "nextId");
        id = n.field("Entity", "id");
        x = n.field("Entity", "x");
        y = n.field("Entity", "y");
        z = n.field("Entity", "z");
        vx = n.field("Entity", "velocityX");
        vy = n.field("Entity", "velocityY");
        vz = n.field("Entity", "velocityZ");
        yaw = n.field("Entity", "yaw");
        pitch = n.field("Entity", "pitch");
        yawBefore = n.field("Entity", "prevYaw");
        pitchBefore = n.field("Entity", "prevPitch");
        fall = n.field("Entity", "fallDistance");
        fire = n.field("Entity", "fireTicks");
        air = n.field("Entity", "air");
        onGround = n.field("Entity", "onGround");
        dead = n.field("Entity", "dead");
        health = n.field("LivingEntity", "health");
        inventory = n.field("PlayerEntity", "inventory");
        slots = n.field("PlayerInventory", "main");
        markDead = n.call("Entity", "markDead");
        setPosition = n.call("Entity", "setPosition", "double", "double", "double");
        setAngles = n.call("Entity", "setPositionAndAnglesKeepPrevAngles", "double", "double", "double", "float", "float");
        create = n.call("EntityRegistry", "create", "String", "World");
        spawn = n.call("World", "spawnEntity", "Entity");

        entities = n.field("World", "entities");
        random = n.field("World", "random");
        monsters = n.field("World", "allowMonsterSpawning");
        animals = n.field("World", "allowMobSpawning");
        chunkSource = n.field("World", "chunkSource");
        setTime = n.call("World", "setTime", "long");
        getTime = n.call("World", "getTime");
        setBlock = n.call("World", "setBlock", "int", "int", "int", "int", "int");
        saveWorld = n.call("World", "saveWithLoadingDisplay", "boolean", "LoadingDisplay");
        chunks = n.field("ChunkCache", "chunks");
        chunkX = n.field("Chunk", "x");
        chunkZ = n.field("Chunk", "z");
        blockId = n.call("Chunk", "getBlockId", "int", "int", "int");
        blockMeta = n.call("Chunk", "getBlockMeta", "int", "int", "int");
    }
}
