package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.seaborne.SeaborneKit;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Blocking leading Seaborne, second ability: a parry while a trident sits anywhere on your hotbar sends you through the
 * attacker in a Riptide spin, wet or dry. The spin hits everything it passes for the trident's attack damage and shoves
 * it aside. The trident never leaves the hotbar.
 */
public final class SpindriftParry extends ShieldAbility<SpindriftParry.Config> {
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final Id IMPALING = Id.minecraft("impaling");
  private static final Id CHANNELING = Id.minecraft("channeling");
  private static final Id RIPTIDE_THREE = Id.minecraft("item.trident.riptide_3");
  private static final int HOTBAR = 9;
  private static final double LOOK_AHEAD = 0.5D;

  private final Map<UUID, Spin> spins = playerState();

  public SpindriftParry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"), Hook.PARRY);
  }

  @Override
  public void unregister() {
    for (Spin spin : spins.values()) {
      spin.cancel();
    }
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (!spins.containsKey(defender.uuid()) && bestTrident(defender) != null) {
      fire(defender, attacker, null, false);
    }
  }

  /** The hotbar trident that hits hardest: the most Channeling, then the most Impaling, then the lowest slot. */
  private static @Nullable ItemRef bestTrident(PlayerRef p) {
    ItemRef best = null;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = p.inventory().item(slot);
      if (item == null || item.isEmpty() || !TRIDENT.equals(item.type())) {
        continue;
      }
      if (best == null || rank(item) > rank(best)) {
        best = item;
      }
    }
    return best;
  }

  private static int rank(ItemRef trident) {
    return trident.enchantmentLevel(CHANNELING) * 100 + trident.enchantmentLevel(IMPALING);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    ItemRef trident = bestTrident(p);
    if (trident == null || spins.containsKey(p.uuid())) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    Vec3 dir = GuardFx.level(p);
    Loc origin = p.location();
    double reach = byLevel(c.distanceByLevel, level);
    double step = reach / Math.max(1, c.spinTicks);
    double travel = 0D;
    while (travel + step <= reach + 1.0E-6D && !stops(p.world(), origin.position().add(dir.multiply(travel + step + LOOK_AHEAD)))) {
      travel += step;
    }
    if (travel < c.minSpinBlocks || RiftBlink.admitPredicted(this, p, origin, origin.add(dir.multiply(travel))) == null) {
      return Outcome.MISSED;
    }
    boolean channeling = trident.enchantmentLevel(CHANNELING) > 0;
    int impaling = trident.enchantmentLevel(IMPALING);
    Pose before = p.pose();
    boolean fixed = p.hasFixedPose();
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    Spin spin = new Spin(task);
    spins.put(p.uuid(), spin);
    p.setPose(Pose.SPIN_ATTACK, true);
    GuardFx.cue(this, p, BlockingDeclarations.CUE_SPINDRIFT_PARRY, FxArgs.builder().vector("direction", dir)
            .number("length", travel).integer("ticks", c.spinTicks).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback.particle(Particles.SPLASH, 12, 0D, 0.3D, 0.3D, 0.3D, 0.1D)
            .sound(RIPTIDE_THREE, 0.8F, 1.1F));
    HudStatus.cooldown(p, this, cooldownMillis(level));
    Set<UUID> struck = new HashSet<>();
    double limit = travel;
    double[] done = {0D};
    boolean[] bolted = {false};
    task.set(AdaptApi.scheduler().repeatEntity(p, () -> {
      Vec3 next = origin.position().add(dir.multiply(Math.min(limit, done[0] + step)));
      boolean over = !p.isValid() || p.isDead() || done[0] + step > limit + 1.0E-6D
          || stops(p.world(), next.add(dir.multiply(LOOK_AHEAD)));
      if (!over) {
        done[0] += step;
        p.setVelocity(dir.multiply(step).withY(c.spinDrop));
        for (LivingRef target : swept(p, next)) {
          if (struck.size() >= c.maxTargets) {
            break;
          }
          if (struck.add(target.uuid())) {
            boolean bolt = channeling && !bolted[0] && thundering(p);
            bolted[0] = bolted[0] || bolt;
            strike(p, target, dir, next, impaling, bolt);
          }
        }
      }
      if (over) {
        p.setVelocity(new Vec3(0D, Math.min(0D, p.velocity().y()), 0D));
        p.setPose(before, fixed);
        spins.remove(p.uuid(), spin);
        spin.cancel();
      }
    }, 1L, 1L, () -> {
      spins.remove(p.uuid(), spin);
      p.setPose(before, fixed);
    }));
    return Outcome.QUIET;
  }

  private static boolean thundering(PlayerRef p) {
    return p.world() != null && p.world().isThundering();
  }

  private void strike(PlayerRef p, LivingRef target, Vec3 dir, Vec3 line, int impaling, boolean bolt) {
    Config c = getConfig();
    double damage = c.tridentDamage + (aquatic(target) ? c.impalingPerLevel * impaling : 0D);
    AbilityDamage.deal(target, damage, p);
    Vec3 offset = target.location().position().subtract(line).withY(0D);
    Vec3 side = new Vec3(-dir.z(), 0D, dir.x());
    Vec3 aside = side.multiply(offset.dot(side) < 0D ? -1D : 1D);
    BlockingBash.impact(target, Loc.of(target.world(), target.location().position().subtract(aside)), aside,
        c.knockbackBlocks * c.knockbackSpeedPerBlock, c.knockbackLift, 1, 0);
    if (bolt) {
      SeaborneKit.bolt(p, target, c.channelingDamage);
    }
    GuardFx.cue(this, target, BlockingDeclarations.CUE_SPINDRIFT_PARRY, FxArgs.builder().flag("hit", true)
            .vector("direction", aside).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback.particle(Particles.SPLASH, 8, 0D, 1D, 0D, 0.3D, 0.1D)
            .sound(Sounds.ITEM_TRIDENT_HIT, 0.7F, 1.0F));
  }

  /** Vanilla Impaling applies to water creatures only, not to anything that is merely wet. */
  private boolean aquatic(LivingRef target) {
    return target.has(EntityTrait.WATER_MOB) || target.has(EntityTrait.FISH)
        || getConfig().aquaticTypes.contains(target.type().toString());
  }

  private List<LivingRef> swept(PlayerRef p, Vec3 at) {
    double half = getConfig().sweepWidth * 0.5D;
    double tall = getConfig().sweepHeight * 0.5D;
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : p.world().entitiesIn(Box.around(at.add(0D, tall, 0D), half, tall, half),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.uuid().equals(p.uuid()))) {
      LivingRef target = (LivingRef) entity;
      if (!target.isDead() && target.isValid() && TargetRules.harmable(this, p, target) && !isProtectedFriendly(p, target)
          && (target instanceof PlayerRef || !TargetRules.claimed(target))) {
        found.add(target);
      }
    }
    return found;
  }

  /** Whether the spin must end before {@code at}: a wall, lava or fire, or a drop deeper than the limit. */
  private boolean stops(WorldRef world, Vec3 at) {
    BlockRef feet = world.blockAt((int) Math.floor(at.x()), (int) Math.floor(at.y()), (int) Math.floor(at.z()));
    BlockRef head = feet.relative(0, 1, 0);
    if (!feet.isPassable() || !head.isPassable() || hazard(feet) || hazard(head)) {
      return true;
    }
    for (int down = 1; down <= getConfig().maxDropBlocks + 1; down++) {
      BlockRef below = feet.relative(0, -down, 0);
      if (hazard(below)) {
        return true;
      }
      if (below.isSolid() || below.isLiquid()) {
        return false;
      }
    }
    return true;
  }

  private boolean hazard(BlockRef block) {
    return getConfig().stopBlocks.contains(block.type().toString());
  }

  private record Spin(AtomicReference<TaskHandle> handle) {
    void cancel() {
      TaskHandle running = handle.get();
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("A parry with a trident on your hotbar spins you through the attacker in a Riptide surge, on land or in water.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Length of the spin at levels 1, 2 and 3, in blocks.", impact = "Higher values reach farther.")
    double[] distanceByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Ticks the full spin takes.", impact = "Lower values spin faster.")
    int spinTicks = 8;
    @ConfigDoc(value = "Shortest clear run that still spins, in blocks.", impact = "Higher values refuse spins into nearby walls.")
    double minSpinBlocks = 1D;
    @ConfigDoc(value = "Damage to each creature passed: the trident's own attack damage.", impact = "Higher values hit harder.")
    double tridentDamage = 9D;
    @ConfigDoc(value = "Extra damage per Impaling level on water creatures.", impact = "Higher values reward Impaling more.")
    double impalingPerLevel = 2.5D;
    @ConfigDoc(value = "Damage of the Channeling bolt on the first creature hit in a thunderstorm.", impact = "Higher values make the bolt hit harder.")
    double channelingDamage = 5D;
    @ConfigDoc(value = "Most creatures one spin hits.", impact = "Higher values plough through bigger crowds.")
    int maxTargets = 8;
    @ConfigDoc(value = "Deepest drop ahead the spin carries on over, in blocks.", impact = "Higher values spin down taller steps.")
    int maxDropBlocks = 2;
    @ConfigDoc(value = "Width of the swept path, in blocks.", impact = "Higher values hit creatures farther to the side.")
    double sweepWidth = 1.4D;
    @ConfigDoc(value = "Height of the swept path, in blocks.", impact = "Higher values hit taller creatures higher up.")
    double sweepHeight = 2D;
    @ConfigDoc(value = "Downward speed held through the spin, so it stays low to the ground.", impact = "Lower values press harder to the ground.")
    double spinDrop = -0.08D;
    @ConfigDoc(value = "How far each creature hit is shoved aside, in blocks.", impact = "Higher values clear the path wider.")
    double knockbackBlocks = 2D;
    @ConfigDoc(value = "Shove speed per block of shove, as Bulwark Bash pushes.", impact = "Higher values shove harder.")
    double knockbackSpeedPerBlock = 0.45D;
    @ConfigDoc(value = "Upward push of the shove.", impact = "Higher values tip creatures off their feet.")
    double knockbackLift = 0.2D;
    @ConfigDoc(value = "Creature types that count as water creatures for Impaling besides the water and fish kinds.", impact = "Add types Impaling should hit.")
    List<String> aquaticTypes = new ArrayList<>(List.of("minecraft:drowned", "minecraft:guardian", "minecraft:elder_guardian",
        "minecraft:squid", "minecraft:glow_squid", "minecraft:dolphin", "minecraft:turtle", "minecraft:axolotl", "minecraft:tadpole"));
    @ConfigDoc(value = "Blocks the spin stops before.", impact = "Add blocks the spin should never run into.")
    List<String> stopBlocks = new ArrayList<>(List.of("minecraft:lava", "minecraft:fire", "minecraft:soul_fire",
        "minecraft:powder_snow", "minecraft:cactus", "minecraft:magma_block", "minecraft:sweet_berry_bush"));

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
