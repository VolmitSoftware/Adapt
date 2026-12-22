package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Agility, third ability: an Experimental Resistance save refills your air moves and throws you into
 * a burst of speed; get clear of your attackers and the levels the save cost come back.
 */
public final class CleanGetaway extends PairAbility<CleanGetaway.Config> {
  static final Id CUE_GETAWAY = Id.adapt("discovery/clean_getaway");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private static final Id BREEZE_JUMP = Id.minecraft("entity.breeze.jump");

  private final Map<UUID, Long> pending = playerState();
  private final Subscription saves;

  public CleanGetaway(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    saves = DiscoveryXpResist.onSave(this::saved);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(burstTicks(level) / 20D, 0) + "s", 1);
    statLore(v, Format.f(refundShare(level) * 100D, 0) + "%", 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  private void saved(DiscoveryXpResist.ResistSave save) {
    PlayerRef player = save.player();
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, save);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    DiscoveryXpResist.ResistSave save = context(DiscoveryXpResist.ResistSave.class);
    if (save == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    UnchartedGround.resetAirMoves(player);
    int ticks = burstTicks(use.level());
    player.addEffect(EffectInstance.of(SPEED, ticks, Math.max(0, getConfig().speedAmplifier)));
    player.addEffect(EffectInstance.of(JUMP_BOOST, ticks, Math.max(0, getConfig().jumpAmplifier)));
    Vec3 motion = player.velocity();
    Vec3 trail = new Vec3(-motion.x(), 0D, -motion.z());
    Vec3 back = trail.lengthSquared() < 1.0E-6D ? player.location().direction().multiply(-1D) : trail.normalize();
    cue(player, new FxCue(CUE_GETAWAY, FxArgs.builder().integer("levels", 0).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx
            .trail(Particles.CLOUD, back.x(), 0.1D, back.z(), 1.5D, 8)
            .sound(BREEZE_JUMP, 0.8F, 1.0F));
    int spent = save.levelsSpent();
    if (spent > 0) {
      long token = System.nanoTime();
      pending.put(player.uuid(), token);
      int level = use.level();
      AdaptApi.scheduler().runEntity(player, () -> settle(player, spent, level, token), Math.max(1, getConfig().checkDelayTicks));
    }
    return Outcome.QUIET;
  }

  /** The check after the burst: with no pursuer near, the save's levels come back up to the refunded share. */
  private void settle(PlayerRef player, int spent, int level, long token) {
    Long current = pending.get(player.uuid());
    if (current == null || current != token) {
      return;
    }
    pending.remove(player.uuid());
    if (!player.isOnline() || getActiveLevel(player) <= 0 || pursued(player)) {
      return;
    }
    int refund = refund(spent, level);
    if (refund <= 0) {
      return;
    }
    player.giveExpLevels(refund);
    HudStatus.show(player, TextFormat.GREEN + "+" + refund + " XP " + Text.key("adapt.gui.common.levels").resolve());
    cue(player, new FxCue(CUE_GETAWAY, FxArgs.builder().integer("levels", refund).build()), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.only(player)
            .particle(Particles.dust(SkillMaterial.DISCOVERY_BRASS, 0.7F), 6, 0D, 1.2D, 0D, 0.3D, 0.02D)
            .sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6F, 1.0F));
  }

  /** Whether a mob that targets the player, or a player who hit them within the window, is inside the clear radius. */
  boolean pursued(PlayerRef player) {
    double radius = getConfig().clearRadius;
    double square = radius * radius;
    for (EntityRef entity : player.world().nearbyEntities(player.location().position(), radius, radius, radius)) {
      if (entity instanceof MobRef mob && mob.isValid() && mob.target() != null && player.uuid().equals(mob.target().uuid())
          && mob.location().distanceSquared(player.location()) <= square) {
        return true;
      }
    }
    for (PlayerRef attacker : CombatTag.recentAttackers(player, getConfig().attackerWindowMillis)) {
      if (attacker.world().equals(player.world()) && attacker.location().distanceSquared(player.location()) <= square) {
        return true;
      }
    }
    return false;
  }

  int refund(int spent, int level) {
    return Math.min(spent, (int) Math.round(spent * refundShare(level)));
  }

  int burstTicks(int level) {
    return Math.max(1, byLevel(getConfig().burstTicksByLevel, level));
  }

  double refundShare(int level) {
    return Math.max(0D, byLevel(getConfig().refundShareByLevel, level));
  }

  @Override
  public void unregister() {
    saves.cancel();
    super.unregister();
  }

  @ConfigDescription("An Experimental Resistance save refills your air moves and gives a burst of speed; get clear and the levels come back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long Speed and Jump Boost last after a save at levels 1, 2 and 3, in ticks.", impact = "Higher values give a longer escape.")
    int[] burstTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Speed amplifier of the burst; 2 is Speed III.", impact = "Higher values run faster.")
    int speedAmplifier = 2;
    @ConfigDoc(value = "Jump Boost amplifier of the burst; 1 is Jump Boost II.", impact = "Higher values jump higher.")
    int jumpAmplifier = 1;
    @ConfigDoc(value = "Share of the save's levels given back after a clean escape, at levels 1, 2 and 3.", impact = "Higher values give more back; never more than the save took.")
    double[] refundShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Radius around you that must be free of pursuers for the refund, in blocks.", impact = "Higher values ask for a longer getaway.")
    double clearRadius = 12D;
    @ConfigDoc(value = "Ticks after the save before the escape is checked.", impact = "Higher values give more time to get clear.")
    int checkDelayTicks = 80;
    @ConfigDoc(value = "How recently a player must have hit you to count as a pursuer, in milliseconds.", impact = "Higher values keep attackers counted longer.")
    long attackerWindowMillis = 10_000L;
  }
}
