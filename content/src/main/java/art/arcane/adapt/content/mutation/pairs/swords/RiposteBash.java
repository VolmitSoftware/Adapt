package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Swords leading Blocking, second ability: the sword hit that spends a Riposte Window also strikes the hostile
 * creatures around you for a share of its final damage and throws them back with Bulwark Bash's force.
 */
public final class RiposteBash extends PairAbility<RiposteBash.Config> {
  private final Map<UUID, Long> spending = playerState();

  public RiposteBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(SwordsRiposteWindow.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().splashByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
  }

  /** Notes the hit that is about to spend an armed riposte, before Riposte Window consumes the arming. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (Ripostes.riposteHit(this, e) != null) {
      spending.put(((PlayerRef) e.damager()).uuid(), e.dispatchId());
    }
  }

  /** The noted hit with its final damage, once every handler has had its say. */
  @Handle(priority = EventPriority.MONITOR)
  public void landed(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef struck)) {
      return;
    }
    Long noted = spending.remove(player.uuid());
    if (noted == null || noted != e.dispatchId() || e.isCancelled() || e.finalDamage() <= 0D) {
      return;
    }
    fire(player, struck, player.location(), Mutations.farmed(player, struck), new Strike(struck, e.finalDamage()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    PlayerRef player = use.player();
    if (strike == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double radius = byLevel(getConfig().radiusByLevel, level);
    double share = byLevel(getConfig().splashByLevel, level);
    double force = force(player);
    List<LivingRef> caught = new ArrayList<>();
    for (LivingRef other : SwordsKit.around(player, player.location(), radius)) {
      if (caught.size() >= getConfig().maxTargets) {
        break;
      }
      if (!other.uuid().equals(strike.struck().uuid()) && caught(player, other)) {
        caught.add(other);
      }
    }
    if (caught.isEmpty()) {
      return Outcome.MISSED;
    }
    Loc origin = player.location();
    for (LivingRef other : caught) {
      double damage = strike.damage() * share * (other instanceof PlayerRef ? getConfig().playerSplashFactor : 1D);
      AdaptApi.scheduler().runEntity(other, () -> {
        if (!other.isValid() || other.isDead() || !TargetRules.harmable(this, player, other)) {
          return;
        }
        BlockingBash.impact(other, origin, origin.direction(), force, getConfig().upwardKnockback, getConfig().slowTicks, 0);
        AbilityDamage.deal(other, damage, player);
      });
    }
    addStat(player, "swords.riposte-bash.struck", caught.size());
    show(player, radius, caught);
    return Outcome.QUIET;
  }

  private boolean caught(PlayerRef player, LivingRef other) {
    if (other.isDead() || !other.isValid() || !TargetRules.harmable(this, player, other)) {
      return false;
    }
    return other instanceof PlayerRef || other.has(EntityTrait.ENEMY);
  }

  /** Bulwark Bash's shove force at the player's level, at least its first level's. */
  private double force(PlayerRef player) {
    BlockingBulwarkBash bash = PairAbility.owned(BlockingBulwarkBash.ID, BlockingBulwarkBash.class);
    return bash == null ? getConfig().fallbackKnockback : bash.getKnockback(Math.max(1, bash.getActiveLevel(player)));
  }

  private void show(PlayerRef player, double radius, List<LivingRef> caught) {
    Loc feet = player.location();
    cue(feet.add(0, 0.1D, 0), new FxCue(SwordsPairCues.RIPOSTE_BASH, FxArgs.builder().number("radius", radius)
        .integer("struck", caught.size()).vector("direction", feet.direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter emitter) -> emitter
            .dustRing(radius, Math.max(12, (int) Math.round(radius * 8D)), 1.2F)
            .chord(Sounds.ITEM_SHIELD_BLOCK, 0.9F, 0.6F, Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.9F, 1.0F));
    for (LivingRef other : caught) {
      Loc at = other.location().add(0, other.height() * 0.6D, 0);
      cue(at, new FxCue(SwordsPairCues.RIPOSTE_BASH, FxArgs.builder().flag("spark", true)
          .vector("direction", at.position().subtract(feet.position()).withY(0D)).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
          player, (FxEmitter emitter) -> emitter.particle(Particles.CRIT, 6, 0.2D, 0.2D, 0.2D, 0.2D, 0D));
    }
  }

  /** The riposte hit that was spent: its target and the damage it finally dealt. */
  private record Strike(LivingRef struck, double damage) {
  }

  @ConfigDescription("The sword hit that spends a Riposte Window also strikes the hostile creatures around you for a share of its damage and throws them back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the riposte hit's final damage each other creature takes at levels 1, 2 and 3.", impact = "Higher values make the ring cut deeper.")
    double[] splashByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Blocks around you the ring reaches at levels 1, 2 and 3.", impact = "Higher values catch creatures farther away.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Share of the splash a player takes when PvP allows the hit.", impact = "Higher values hurt players more.")
    double playerSplashFactor = 0.5D;
    @ConfigDoc(value = "Most creatures one riposte strikes besides its target.", impact = "Higher values handle bigger crowds.")
    int maxTargets = 8;
    @ConfigDoc(value = "Upward push of the shove.", impact = "Higher values lift creatures more.")
    double upwardKnockback = 0.3D;
    @ConfigDoc(value = "Ticks of Slowness I on each creature struck.", impact = "Higher values hold them longer.")
    int slowTicks = 20;
    @ConfigDoc(value = "Horizontal push used only when Bulwark Bash is not registered on the server.", impact = "Higher values throw creatures farther.")
    double fallbackKnockback = 0.9D;
  }
}
