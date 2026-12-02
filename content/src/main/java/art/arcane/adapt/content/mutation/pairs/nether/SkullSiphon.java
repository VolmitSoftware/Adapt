package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBlood;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Nether leading TragOul, first ability: a wither skull you throw drinks from what it hits: part of its damage heals
 * you and what you cannot use fills your blood reservoir. At the top level, a mob the skull kills bursts in a plague
 * nova.
 */
public final class SkullSiphon extends PairAbility<SkullSiphon.Config> {
  public SkullSiphon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crying_obsidian"));
    NetherSkullToss.onImpact(getClass().getName(), (NetherSkullToss.Impact impact) -> {
      PlayerRef player = impact.thrower();
      if (impact.entity() instanceof LivingRef victim && !victim.uuid().equals(player.uuid())
          && getActiveLevel(player) > 0 && canDamageTarget(player, victim)) {
        fire(player, victim, victim.location(), Mutations.farmed(player, victim), impact);
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().siphonByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = NetherKit.skullThrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef victim) || victim.uuid().equals(player.uuid())
        || e.finalDamage() <= 0D || getActiveLevel(player) <= 0 || !canDamageTarget(player, victim)) {
      return;
    }
    fire(player, victim, victim.location(), Mutations.farmed(player, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    NetherSkullToss.Impact impact = context(NetherSkullToss.Impact.class);
    LivingRef victim = use.target();
    if ((e == null && impact == null) || victim == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double dealt = e != null ? e.finalDamage() : NetherSkullToss.DIRECT_DAMAGE;
    boolean lethal = e != null ? e.finalDamage() >= victim.health() + victim.absorption() : victim.isDead();
    double drunk = Math.min(dealt, e != null ? victim.health() + victim.absorption() : dealt)
        * byLevel(getConfig().siphonByLevel, use.level());
    double heal = Math.min(drunk, Math.max(0D, player.maxHealth() - player.health()));
    if (heal > 0D) {
      player.setHealth(player.health() + heal);
    }
    double stored = TragoulBlood.fill(AdaptApi.content().skill(Id.adapt("tragoul")).orElse(null), player, drunk - heal);
    if (impact != null && heal > 0D) {
      Fx.cue(this, victim.location().add(0D, victim.height() * 0.5D, 0D), new FxCue(NetherDeclarations.Cues.SKULL_SIPHON,
              FxArgs.builder().entity("to", player.uuid()).number("heal", heal).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          });
    }
    if (use.level() >= getConfig().novaFromLevel && lethal) {
      nova(player, victim);
    }
    if (heal <= 0D && stored <= 0D) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0D, 1D, 0D), FxCue.of(NetherDeclarations.Cues.SIPHON_DRINK), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.SOUL, 6, 0.4D));
    return Outcome.INSTANT;
  }

  private void nova(PlayerRef player, LivingRef corpse) {
    Loc at = corpse.location();
    double radius = getConfig().novaRadius;
    double damage = Math.min(getConfig().novaMaxDamage, corpse.maxHealth() * getConfig().novaHealthShare);
    int hit = 0;
    for (EntityRef nearby : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (hit >= getConfig().novaMaxTargets) {
        break;
      }
      if (nearby instanceof LivingRef living && !(nearby instanceof PlayerRef) && !living.uuid().equals(corpse.uuid())
          && nearby.has(EntityTrait.ENEMY) && !living.isDead() && canDamageTarget(player, living)) {
        AdaptApi.scheduler().runEntity(living, () -> AbilityDamage.deal(living, damage, player));
        hit++;
      }
    }
    if (ShockPort.current().available()
        && ShockPort.current().shock(at, new ShockSpec(radius, 0.4D, 8, player))) {
      return;
    }
    Looks.wave(this, at, 0.3D, radius, 10, new Rgb(70, 210, 220), FxKind.AESTHETIC, player);
    fx(at.add(0D, 0.5D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .sound(
Sounds.ENTITY_WITHER_HURT, 0.6F, 0.8F);
  }

  @ConfigDescription("Skull hits heal you and fill your blood reservoir; at the top level skull kills burst.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of skull damage drunk, at levels 1, 2 and 3.", impact = "Higher values heal and store more.")
    double[] siphonByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "First level at which a skull kill bursts.", impact = "Lower values burst sooner; 4 or more turns it off.")
    int novaFromLevel = 3;
    @ConfigDoc(value = "Radius of the burst in blocks.", impact = "Higher values hit more of a crowd.")
    double novaRadius = 4D;
    @ConfigDoc(value = "Share of the corpse's max health the burst deals.", impact = "Higher values burst harder.")
    double novaHealthShare = 0.25D;
    @ConfigDoc(value = "Most damage one burst deals to each mob.", impact = "Higher values let big corpses burst harder.")
    double novaMaxDamage = 8D;
    @ConfigDoc(value = "Most mobs one burst hits.", impact = "Higher values hit more of a crowd.")
    int novaMaxTargets = 6;
  }
}
