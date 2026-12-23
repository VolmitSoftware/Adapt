package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneRainFed;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidalWard;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Seaborne leading Blocking, second ability: each hit blocked from a natural mob or a player soaks the blocker for a
 * few seconds. While soaked and dry they count as wet for Tidal Ward, Rain-Fed's hunger cover, Leviathan's wet
 * regeneration one level lower, and Storm Strike, and for nothing else that reads wet.
 */
public final class SprayShield extends PairAbility<SprayShield.Config> {
  private static final long TICK_MILLIS = 500L;
  /** The exhaustion Rain-Fed holds while wet. */
  private static final Set<EntityExhaustionEvent.Reason> FED = EnumSet.of(
      EntityExhaustionEvent.Reason.BLOCK_MINED, EntityExhaustionEvent.Reason.DAMAGED, EntityExhaustionEvent.Reason.ATTACK,
      EntityExhaustionEvent.Reason.JUMP_SPRINT, EntityExhaustionEvent.Reason.JUMP, EntityExhaustionEvent.Reason.SWIM,
      EntityExhaustionEvent.Reason.WALK_UNDERWATER, EntityExhaustionEvent.Reason.WALK_ON_WATER,
      EntityExhaustionEvent.Reason.SPRINT, EntityExhaustionEvent.Reason.CROUCH, EntityExhaustionEvent.Reason.WALK);

  /** When each player's soak dries, epoch millis. */
  private final Map<UUID, Long> soakedUntil = playerState();
  private final Map<UUID, FxAttach> drips = playerState();
  private final Subscription blocks;
  private final Subscription storm;

  public SprayShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wet_sponge"));
    setInterval(TICK_MILLIS);
    blocks = MirrorGuard.onBlocked(this::blocked);
    storm = SeaborneStormStrike.wetOverride(getId(), (PlayerRef attacker, LivingRef target) -> soaked(attacker));
  }

  @Override
  public void unregister() {
    blocks.cancel();
    storm.cancel();
    drips.values().forEach(FxAttach::end);
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().soakMillisByLevel, level), 0), 1);
    statLore(v, Format.f(-getConfig().regenStep, 0), 2);
  }

  /** A raised shield, a guard or Trident Guard fully stopped a hit. */
  private void blocked(PlayerRef defender, EntityDamageByEntityEvent hit) {
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    if (attacker == null || attacker.uuid().equals(defender.uuid()) || getActiveLevel(defender) <= 0
        || Mutations.farmed(defender, attacker)) {
      return;
    }
    fire(defender, attacker, defender.location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (context(EntityDamageByEntityEvent.class) == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long soak = byLevel(getConfig().soakMillisByLevel, use.level());
    long until = System.currentTimeMillis() + soak;
    soakedUntil.put(player.uuid(), until);
    SeaborneTidalWard ward = SeaborneKit.ward();
    if (ward != null) {
      ward.holdDrain(player.uuid(), until);
    }
    spray(player, soak);
    return Outcome.QUIET;
  }

  /** Whether the player's soak is still running. */
  private boolean soaked(PlayerRef player) {
    Long until = soakedUntil.get(player.uuid());
    return until != null && System.currentTimeMillis() < until;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> tick(player));
      }
    }
  }

  void tick(PlayerRef player) {
    if (!soaked(player)) {
      dry(player);
      return;
    }
    if (SeaborneWet.isWet(player)) {
      return;
    }
    feedWard(player);
    regenerate(player);
    dripFallback(player);
  }

  /** Tidal Ward builds at its own rate, its post-hit pause still applying. */
  private static void feedWard(PlayerRef player) {
    SeaborneTidalWard ward = SeaborneKit.ward();
    int level = SeaborneKit.wardLevel(player);
    if (ward != null && level > 0 && !ward.paused(player)) {
      SeaborneKit.addWard(player, ward.getGainPerSecond(level) * TICK_MILLIS / 1000D);
    }
  }

  private void regenerate(PlayerRef player) {
    Leviathan leviathan = PairAbility.owned(Leviathan.ID, Leviathan.class);
    int amplifier = leviathan == null ? -1 : leviathan.wetAmplifier(player);
    if (amplifier >= 0 && amplifier + getConfig().regenStep >= 0) {
      SeaborneWet.refreshRegeneration(player, amplifier + getConfig().regenStep);
    }
  }

  /** Rain-Fed's hunger cover while soaked and dry. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityExhaustionEvent e) {
    PlayerRef player = e.player();
    if (FED.contains(e.reason()) && e.exhaustion() > 0F && soaked(player) && !SeaborneWet.isWet(player)
        && SeaborneKit.level(player, SeaborneRainFed.ID) > 0) {
      e.setExhaustion(0F);
    }
  }

  /** Spray bursts off the shield; the drips start or run longer. */
  private void spray(PlayerRef player, long soakMillis) {
    Loc shield = FxAnchors.shield(player, Hand.OFF_HAND);
    int ticks = (int) Math.max(1L, soakMillis / 50L);
    cue(shield, new FxCue(SeaborneDeclarations.Cues.SPRAY_SHIELD, FxArgs.builder().flag("spray", true)
            .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.SPLASH, getConfig().plainSpray, 0D, 0D, 0D, 0.35D, 0.1D)
            .particle(Particles.dust(SkillMaterial.SEABORNE_FOAM, 0.8F), 4, 0D, 0D, 0D, 0.25D, 0D)
            .sound(Sounds.ENTITY_PLAYER_SPLASH, 0.5F, 1.5F));
    FxArgs args = FxArgs.builder().flag("soak", true).integer("ticks", ticks).build();
    FxAttach attach = drips.get(player.uuid());
    if (attach != null && attach.active()) {
      attach.update(args);
      return;
    }
    attach = Fx.attach(this, player, new FxCue(SeaborneDeclarations.Cues.SPRAY_SHIELD, args), FxKind.AESTHETIC, player);
    if (attach.active()) {
      drips.put(player.uuid(), attach);
    }
  }

  private void dripFallback(PlayerRef player) {
    Loc body = player.location().add(0D, player.height() * 0.6D, 0D);
    double reach = getConfig().plainReach;
    FxAttach attach = drips.get(player.uuid());
    Predicate<PlayerRef> audience = GearRigs.audience(attach != null && attach.active());
    for (PlayerRef viewer : body.world().players()) {
      if (audience.test(viewer) && viewer.location().distanceSquared(body) <= reach * reach) {
        fx(body, FxPriority.AMBIENT, FxKind.AESTHETIC, player).only(viewer)
            .particle(Particles.dust(SkillMaterial.SEABORNE_WATER, 0.6F), 3, 0D, 0D, 0D, 0.3D, 0D);
      }
    }
  }

  private void dry(PlayerRef player) {
    soakedUntil.remove(player.uuid());
    FxAttach attach = drips.remove(player.uuid());
    if (attach != null) {
      attach.end();
    }
  }

  @ConfigDescription("Each hit you block soaks you for a few seconds: your ward builds, Rain-Fed covers hunger, you regenerate and Storm Strike strikes as if you stood in rain.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long one blocked hit soaks you at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you wet longer after a block.")
    long[] soakMillisByLevel = {5_000L, 7_000L, 10_000L};
    @ConfigDoc(value = "Regeneration levels added to Leviathan's wet regeneration while soaked; -1 is one level lower.", impact = "Higher values heal faster while soaked.")
    int regenStep = -1;
    @ConfigDoc(value = "Splash particles players without the Adapt client see on each block.", impact = "Visual only.")
    int plainSpray = 10;
    @ConfigDoc(value = "How far away players without the Adapt client see the drips, in blocks.", impact = "Visual only.")
    double plainReach = 24D;
  }
}
