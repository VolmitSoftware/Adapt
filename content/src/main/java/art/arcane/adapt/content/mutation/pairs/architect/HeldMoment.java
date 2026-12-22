package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Chronos, third ability: a block placed beside a hostile stops time around it. Every non-boss
 * hostile near the block is frozen for a moment and shots passing by it hang in the air; players and bosses there are
 * only slowed. Each creature can be held once per immunity window.
 */
public final class HeldMoment extends PairAbility<HeldMoment.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Map<UUID, Long> immuneUntil = new ConcurrentHashMap<>();

  public HeldMoment(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
  }

  @Override
  public void unregister() {
    immuneUntil.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().freezeMillisByLevel, level), 1), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !player.gameMode().isSurvivalLike() || getActiveLevel(player) <= 0
        || !hostileNear(player, e.block(), getConfig().triggerRange)) {
      return;
    }
    fire(player, null, e.block().center(), false, e.block());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef placed = context(BlockRef.class);
    if (placed == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().freezeMillisByLevel, use.level());
    int ticks = (int) Math.max(1L, millis / 50L);
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    Loc center = placed.center();
    long now = AdaptApi.clock().millis();
    immuneUntil.values().removeIf((Long until) -> until <= now);
    FrozenMoment frozen = owned(FrozenMoment.ID, FrozenMoment.class);
    List<LivingRef> held = new ArrayList<>();
    int slowed = 0;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (!(entity instanceof LivingRef living) || living.uuid().equals(player.uuid()) || living.isDead()
          || living.location().position().distance(center.position()) > radius) {
        continue;
      }
      if (living instanceof PlayerRef other) {
        if (!TargetRules.isAlly(player, other) && canDamageTarget(player, other)) {
          slow(other);
          slowed++;
        }
        continue;
      }
      if (!hostile(living) || !canDamageTarget(player, living) || isProtectedFriendly(player, living)) {
        continue;
      }
      if (TargetRules.isBoss(living)) {
        slow(living);
        slowed++;
        continue;
      }
      if (immuneUntil.getOrDefault(living.uuid(), 0L) > now || !freeze(frozen, player, living, millis, ticks)) {
        continue;
      }
      immuneUntil.put(living.uuid(), now + getConfig().perEntityImmunityMillis);
      held.add(living);
    }
    if (held.isEmpty() && slowed == 0) {
      return Outcome.MISSED;
    }
    for (LivingRef mob : held) {
      holdShots(player, frozen, mob, ticks, ticks);
      Loc feet = mob.location();
      cue(feet, new FxCue(ArchitectDeclarations.Cues.HELD_MOMENT, FxArgs.builder().integer("ticks", ticks)
              .number("height", mob.height()).flag("mob", true).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
          (FxEmitter fallback) -> fallback
              .dustRing(SkillMaterial.ARCHITECT_MORTAR, 0.5D, 10, 0.7F)
              .particle(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.6F), 4, 0D, mob.height() * 0.5D, 0D, 0.25D, 0D));
      ArchitectPlain.packCard(this, feet.add(0D, mob.height() * 0.5D, 0D), player, PackLook.STASIS_SMALL,
          SkillMaterial.ARCHITECT_MORTAR, Math.max(0.8D, mob.height()), Quat.IDENTITY, ticks);
    }
    cue(placed.location().add(0.5D, 1.02D, 0.5D), new FxCue(ArchitectDeclarations.Cues.HELD_MOMENT, FxArgs.builder()
            .integer("ticks", ticks).number("radius", radius).flag("mob", false).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .ring(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), 0.6D, 12, 0D)
            .sound(Id.minecraft("block.bell.use"), 0.5F, 0.6F));
    addStat(player, "architect.held-moment.frozen", held.size());
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  private static boolean freeze(FrozenMoment frozen, PlayerRef player, LivingRef mob, long millis, int ticks) {
    if (frozen != null) {
      return frozen.freeze(player, mob, millis);
    }
    if (mob.has(EntityTrait.BOSS) || !ChronosTime.freeze(mob, ticks)) {
      return false;
    }
    mob.setVelocity(Vec3.ZERO);
    return true;
  }

  /** Shots passing within a block of the frozen {@code mob} hang until its freeze ends, checked every few ticks. */
  private void holdShots(PlayerRef player, FrozenMoment frozen, LivingRef mob, int left, int total) {
    if (frozen == null || left <= 0 || !mob.isValid() || mob.isDead()) {
      return;
    }
    frozen.holdProjectiles(player, mob.location(), Vec3.UP, Math.max(1D, mob.height()), left * 50L);
    int every = Math.max(1, getConfig().shotScanTicks);
    AdaptApi.scheduler().runEntity(mob, () -> holdShots(player, frozen, mob, left - every, total), every);
  }

  private void slow(LivingRef living) {
    living.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
  }

  private static boolean hostile(LivingRef living) {
    return living.has(EntityTrait.ENEMY) || living.has(EntityTrait.MONSTER);
  }

  private static boolean hostileNear(PlayerRef player, BlockRef block, double range) {
    Loc center = block.center();
    for (EntityRef entity : center.world().nearbyEntities(center.position(), range, range, range)) {
      if (entity instanceof LivingRef living && !(living instanceof PlayerRef) && !living.isDead() && hostile(living)
          && living.location().position().distance(center.position()) <= range && !living.uuid().equals(player.uuid())) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Placing a block beside a hostile freezes the hostiles around it for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How close to a hostile mob the placed block must be, in blocks.", impact = "Higher values trigger from further away.")
    double triggerRange = 3D;
    @ConfigDoc(value = "Radius around the placed block that freezes, at levels 1, 2 and 3, in blocks.", impact = "Higher values freeze more mobs at once.")
    double[] radiusByLevel = {2D, 3D, 3D};
    @ConfigDoc(value = "How long a mob stays frozen at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold mobs longer.")
    long[] freezeMillisByLevel = {2_000L, 2_500L, 3_000L};
    @ConfigDoc(value = "How long a frozen creature cannot be frozen again, in milliseconds.", impact = "Lower values let one mob be held more often.")
    long perEntityImmunityMillis = 15_000L;
    @ConfigDoc(value = "How long players and bosses in range are slowed instead, in ticks.", impact = "Higher values slow them longer.")
    int slowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier for players and bosses in range; 1 is Slowness II.", impact = "Higher values slow them more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Ticks between checks for shots passing a frozen mob.", impact = "Lower values catch fast shots more reliably and cost more.")
    int shotScanTicks = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
