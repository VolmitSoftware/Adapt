package art.arcane.adapt.content.mutation.pairs.swords;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsExecutionersEdge;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Swords leading Tragoul, second ability: an Executioner's Edge kill bursts in a second blood nova carrying the extra
 * share of the dead mob's health on top of Corpse Explosion's.
 */
public final class ExecutionBurst extends PairAbility<ExecutionBurst.Config> {
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Rgb BURST_BLOOD = Rgb.of(0x8A1E1E);

  private final FallenKills kills = new FallenKills();

  public ExecutionBurst(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"));
    requires(SwordsExecutionersEdge.ID, TragoulCorpseExplosion.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().shareMultiplierByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    kills.noteHit(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = kills.executioner(e);
    if (killer == null || getActiveLevel(killer) <= 0 || SwordsKit.level(killer, TragoulCorpseExplosion.ID) <= 0) {
      return;
    }
    fire(killer, null, e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    LivingRef victim = e.entity();
    double extra = Math.max(0D, byLevel(getConfig().shareMultiplierByLevel, use.level()) - 1D);
    double damage = Math.min(getConfig().maxDamage, SwordDuels.maxHealth(victim) * getConfig().healthShare * extra);
    if (damage <= 0D) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc center = victim.location();
    int hit = 0;
    for (LivingRef target : SwordsKit.around(player, center, getConfig().radius)) {
      if (hit >= getConfig().maxTargets) {
        break;
      }
      if (target.uuid().equals(victim.uuid()) || player.uuid().equals(target.tameOwner()) || isProtectedFriendly(player, target)
          || !(target instanceof PlayerRef ? canPVP(player, target.location()) : canPVE(player, target))) {
        continue;
      }
      target.damage(damage, MAGIC, player);
      hit++;
    }
    ParticleSpec chips = Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("bone_block")));
    cue(center, new FxCue(SwordsPairCues.EXECUTION_BURST, FxArgs.builder().number("radius", getConfig().radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .ring(Particles.dust(BURST_BLOOD, 1.2F), 1.5D, 16, 0.4D)
            .particle(chips, 6, 0D, 0.3D, 0D, 0.5D, 0D));
    SwordsPack.card(this, center, player, PackLook.BLOOD_SMALL, null, 0.5D, 8);
    return hit > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Executioner's Edge kills burst harder, adding to Corpse Explosion's share of the dead mob's health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Corpse Explosion share of the dead mob's health, as a multiple, at levels 1, 2 and 3.", impact = "Higher values make the extra burst hit harder; 1 adds nothing.")
    double[] shareMultiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Share of the dead mob's maximum health the base burst stands for.", impact = "Higher values make the extra burst hit harder.")
    double healthShare = 0.25D;
    @ConfigDoc(value = "Radius of the extra burst in blocks.", impact = "Higher values hit mobs farther from the body.")
    double radius = 4D;
    @ConfigDoc(value = "Most creatures the extra burst hits.", impact = "Higher values hit more of a crowd.")
    int maxTargets = 8;
    @ConfigDoc(value = "Most damage the extra burst deals to one creature.", impact = "Higher values let big kills hit harder.")
    double maxDamage = 20D;
  }
}
