package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.client.ui.MinecraftUiWorld;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.mod.fidelity.field.FieldState;
import art.arcane.adapt.mod.fidelity.state.HeldItemLift;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.registry.entity.AdaptEffectAnchor;
import art.arcane.adapt.mod.registry.entity.AdaptField;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/** The few Minecraft calls the fx runtime makes: particles, sounds, entity positions, assets and the client thread. */
final class ClientFx {
    /** Squared distance from the first-person eye inside which a particle would cover the view; it is not drawn. */
    static final double EYE_CLEARANCE_SQUARED = 2.25D;
    /** Squared distance from the player's eye inside which a flat decal sprite is not drawn, in any camera mode. */
    static final double DECAL_CLEARANCE_SQUARED = 4.0D;
    /** Largest sprite half-width, as a share of its distance from the first-person eye. */
    static final double EYE_SHARE = 0.12D;
    private static final String VEIL_DESCRIPTION = "effect.adapt.veil";
    private static final String FLOWING = "flowing_";
    private static final int ITEM_PARTICLE_LIMIT = 256;
    private static final Map<Id, ParticleSpec> ITEM_PARTICLES = new ConcurrentHashMap<>();
    private static final MinecraftUiWorld CAMERA = new MinecraftUiWorld();

    private ClientFx() {
    }

    static void runOnClient(Runnable task) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.isSameThread()) {
            task.run();
        } else {
            minecraft.execute(task);
        }
    }

    static boolean particleKnown(Id type) {
        return BuiltInRegistries.PARTICLE_TYPE.containsKey(ModRefs.identifier(type)) || SpriteDefinitions.has(type);
    }

    static boolean inWorld() {
        return Minecraft.getInstance().level != null;
    }

    static void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        if (nearEye(x, y, z) || (decal(spec) && nearPlayerEye(x, y, z, DECAL_CLEARANCE_SQUARED))) {
            return;
        }
        ParticleOptions options = ClientParticles.options(spec);
        if (options == null) {
            return;
        }
        if (forced) {
            level.addAlwaysVisibleParticle(options, x, y, z, vx, vy, vz);
        } else {
            level.addParticle(options, x, y, z, vx, vy, vz);
        }
    }

    /**
     * Whether this client's player, seen in first person, is the actor of a cue that follows {@code entityId}, or,
     * without an entity, was played where that player stands.
     */
    static boolean firstPersonActor(int entityId, Vec3 anchor) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || !minecraft.options.getCameraType().isFirstPerson()) {
            return false;
        }
        if (entityId >= 0) {
            return entityId == player.getId();
        }
        return ActorReach.near(anchor, new Vec3(player.getX(), player.getY(), player.getZ()), player.getBbHeight());
    }

    /** Whether {@code entityId} is this client's own player. */
    static boolean self(int entityId) {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && entityId >= 0 && entityId == player.getId();
    }

    /** Lifts this client's held item back into place when {@code entityId} is its own player. */
    static void raiseHeldItem(int entityId) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && entityId >= 0 && entityId == player.getId()) {
            HeldItemLift.raise(player);
        }
    }

    /** Whether the entity with {@code uuid} is this client's own player. */
    static boolean self(UUID uuid) {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && uuid != null && uuid.equals(player.getUUID());
    }

    /** This client's camera now, or null outside a world. */
    static CueKit.Camera camera() {
        Minecraft minecraft = Minecraft.getInstance();
        UiCamera view = CAMERA.camera(1.0F);
        if (view == null) {
            return null;
        }
        return new CueKit.Camera(view, minecraft.getWindow().getWidth(), minecraft.getWindow().getHeight(),
                minecraft.options.getCameraType().isFirstPerson());
    }

    /** Whether entity {@code entityId}'s main arm is its right; true for anything that is not a living entity here. */
    static boolean rightHanded(int entityId) {
        return !(entity(entityId) instanceof LivingEntity living) || living.getMainArm() == HumanoidArm.RIGHT;
    }

    /** Body yaw of entity {@code entityId} in degrees, its yaw when it has no body, or NaN without the entity. */
    static double bodyYaw(int entityId) {
        Entity entity = entity(entityId);
        if (entity == null) {
            return Double.NaN;
        }
        return entity instanceof LivingEntity living ? living.yBodyRot : entity.getYRot();
    }

    /** Type of what entity {@code entityId} rides, or null. */
    static Id vehicleType(int entityId) {
        Entity entity = entity(entityId);
        Entity vehicle = entity == null ? null : entity.getVehicle();
        return vehicle == null ? null : ModRefs.id(BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()));
    }

    /** Top of the collision box of the block at a cell above its floor, or NaN when it has none or there is no level. */
    static double collisionTop(int x, int y, int z) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return Double.NaN;
        }
        BlockPos pos = new BlockPos(x, y, z);
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return shape.isEmpty() ? Double.NaN : shape.max(Direction.Axis.Y);
    }

    /** The fluid in a cell by its source id, or null. */
    static CueKit.Fluid fluid(int x, int y, int z) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        BlockPos pos = new BlockPos(x, y, z);
        FluidState state = level.getFluidState(pos);
        if (state.isEmpty()) {
            return null;
        }
        Id id = ModRefs.id(BuiltInRegistries.FLUID.getKey(state.getType()));
        if (id.path().startsWith(FLOWING)) {
            id = new Id(id.namespace(), id.path().substring(FLOWING.length()));
        }
        return new CueKit.Fluid(id, state.getHeight(level, pos));
    }

    /** An item crack particle of item {@code type}, one spec per item, or null when this client has no such item. */
    static ParticleSpec itemParticle(Id type) {
        ParticleSpec cached = ITEM_PARTICLES.get(type);
        if (cached != null) {
            return cached;
        }
        Item item = ClientFxCalls.item(type);
        if (item == null || item == Items.AIR) {
            return null;
        }
        ParticleSpec spec = new ParticleSpec(Id.minecraft("item"), new ParticleData.Item(ModRefs.item(new ItemStack(item))));
        if (ITEM_PARTICLES.size() >= ITEM_PARTICLE_LIMIT) {
            ITEM_PARTICLES.clear();
        }
        ITEM_PARTICLES.put(type, spec);
        return spec;
    }

    /** Where entity {@code entityId}'s main-hand blade is now, or null when it is not a living entity here. */
    static CueKit.Blade blade(int entityId) {
        return blade(entity(entityId));
    }

    /** Where the main-hand blade of the entity with {@code uuid} is now, or null when this client does not see it. */
    static CueKit.Blade blade(UUID uuid) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || uuid == null) {
            return null;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (!entity.isRemoved() && uuid.equals(entity.getUUID())) {
                return blade(entity);
            }
        }
        return null;
    }

    private static CueKit.Blade blade(Entity entity) {
        if (!(entity instanceof LivingEntity living)) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        boolean firstPerson = living == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        UiCamera view = CAMERA.camera(1.0F);
        double fov = view == null ? minecraft.options.fov().get() : view.fov();
        net.minecraft.world.phys.Vec3 eye = living.getEyePosition();
        Vec3 feet = new Vec3(living.getX(), living.getY(), living.getZ());
        return new BladePose(new Vec3(eye.x, eye.y, eye.z), feet, living.getYRot(), living.getXRot(), living.yBodyRot,
                ClientFxCalls.swing(living), living.getMainArm() == HumanoidArm.RIGHT, firstPerson, fov).blade();
    }

    /** Whether a point sits so close to the first-person camera that a particle there would fill the screen. */
    static boolean nearEye(double x, double y, double z) {
        return Minecraft.getInstance().options.getCameraType().isFirstPerson() && nearPlayerEye(x, y, z, EYE_CLEARANCE_SQUARED);
    }

    /** Whether a point lies within the squared distance {@code reachSquared} of this client's player's eye. */
    private static boolean nearPlayerEye(double x, double y, double z, double reachSquared) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        double dx = x - player.getX();
        double dy = y - player.getEyeY();
        double dz = z - player.getZ();
        return (dx * dx) + (dy * dy) + (dz * dz) < reachSquared;
    }

    /** Whether {@code spec} draws a flat decal sprite such as a ring or a footprint. */
    private static boolean decal(ParticleSpec spec) {
        SpriteDefinitions.Definition definition = SpriteDefinitions.definition(spec.type());
        return definition != null && definition.motion().equals("decal");
    }

    /**
     * How much a sprite of half-width {@code size} at a point shrinks so it never covers more than a small part of the
     * first-person view: 1 while its half-width stays within an eighth of its distance from the eye, less closer in,
     * and 0 inside the eye clearance, which a sprite can reach after it spawns by drifting or by the player moving.
     */
    static float eyeShrink(double x, double y, double z, float size, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || size <= 0.0F || !minecraft.options.getCameraType().isFirstPerson()) {
            return 1.0F;
        }
        net.minecraft.world.phys.Vec3 eye = player.getEyePosition(partialTick);
        double dx = x - eye.x;
        double dy = y - eye.y;
        double dz = z - eye.z;
        double squared = (dx * dx) + (dy * dy) + (dz * dz);
        if (squared < EYE_CLEARANCE_SQUARED) {
            return 0.0F;
        }
        double allowed = Math.sqrt(squared) * EYE_SHARE;
        return allowed >= size ? 1.0F : (float) (allowed / size);
    }

    /** Whether this client's own player holds the veil effect. */
    static boolean veiled() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (VEIL_DESCRIPTION.equals(effect.getDescriptionId())) {
                return true;
            }
        }
        return false;
    }

    static void sound(Id sound, double x, double y, double z, float volume, float pitch) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && sound != null) {
            level.playLocalSound(x, y, z, SoundEvent.createVariableRangeEvent(ModRefs.identifier(sound)), SoundSource.PLAYERS,
                    volume, pitch, false);
        }
    }

    /** Each effect anchor in the client level with the cue it plays. */
    static void anchors(BiConsumer<Integer, FxCue> found) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof AdaptEffectAnchor anchor && !anchor.isRemoved()) {
                FxCue cue = anchor.cue();
                if (cue != null) {
                    found.accept(anchor.getId(), cue);
                }
            }
        }
    }

    /** A field the client level holds: its network id, style and what it shows. */
    interface FieldVisitor {
        void field(int entityId, Id style, FieldState state);
    }

    /** Each field in the client level. */
    static void fields(FieldVisitor found) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof AdaptField field && !field.isRemoved()) {
                found.field(field.getId(), field.style(), field.state());
            }
        }
    }

    /** Where entity {@code entityId} stands now, or null while the client has no such entity. */
    static Vec3 entityPosition(int entityId) {
        ClientLevel level = Minecraft.getInstance().level;
        Entity entity = level == null || entityId < 0 ? null : level.getEntity(entityId);
        return entity == null || entity.isRemoved() ? null : new Vec3(entity.getX(), entity.getY(), entity.getZ());
    }

    /**
     * How fast entity {@code entityId} moves now in blocks per tick, or null while the client has no such entity.
     * Another player's velocity is not simulated on this client, so theirs is how far they moved over the last tick.
     */
    static Vec3 entityMotion(int entityId) {
        Entity entity = entity(entityId);
        if (entity == null) {
            return null;
        }
        if (entity instanceof Player && entity != Minecraft.getInstance().player) {
            return new Vec3(entity.getX() - entity.xo, entity.getY() - entity.yo, entity.getZ() - entity.zo);
        }
        net.minecraft.world.phys.Vec3 motion = entity.getDeltaMovement();
        return new Vec3(motion.x, motion.y, motion.z);
    }

    /** Where entity {@code entityId} looks, as a unit vector, or null while the client has no such entity. */
    static Vec3 entityLook(int entityId) {
        Entity entity = entity(entityId);
        if (entity == null) {
            return null;
        }
        net.minecraft.world.phys.Vec3 look = entity.getLookAngle();
        return new Vec3(look.x, look.y, look.z);
    }

    /** Where the entity with {@code uuid} stands now, or null when this client does not see it. */
    static Vec3 entityPosition(UUID uuid) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || uuid == null) {
            return null;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (!entity.isRemoved() && uuid.equals(entity.getUUID())) {
                return new Vec3(entity.getX(), entity.getY(), entity.getZ());
            }
        }
        return null;
    }

    private static Entity entity(int entityId) {
        ClientLevel level = Minecraft.getInstance().level;
        Entity entity = level == null || entityId < 0 ? null : level.getEntity(entityId);
        return entity == null || entity.isRemoved() ? null : entity;
    }

    /** Where the player's crosshair rests in the world, or null outside a world. */
    static Vec3 crosshair() {
        Minecraft minecraft = Minecraft.getInstance();
        HitResult hit = minecraft.hitResult;
        if (minecraft.level == null || hit == null) {
            return null;
        }
        return new Vec3(hit.getLocation().x, hit.getLocation().y, hit.getLocation().z);
    }

    /** The text of client asset {@code location}, or null when no pack has it. */
    static String asset(Id location) {
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(ModRefs.identifier(location));
        if (resource.isEmpty()) {
            return null;
        }
        try (BufferedReader reader = resource.get().openAsReader()) {
            return reader.lines().collect(Collectors.joining("\n"));
        } catch (IOException exception) {
            return null;
        }
    }
}
