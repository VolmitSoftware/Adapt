package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/** Swords leading Excavation, third ability: a riposte throws the attacker back and slows it, as Earth Mover does. */
public final class GroundRiposte extends PairAbility<GroundRiposte.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public GroundRiposte(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
    requires(SwordsRiposteWindow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().throwBlocksByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().slowMillisByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = Ripostes.riposteHit(this, e);
    if (combat != null) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Vec3 away = Ripostes.away(player.location().position(), target.location().position(), player.location().direction());
    double speed = byLevel(getConfig().throwBlocksByLevel, level) * getConfig().speedPerBlock;
    target.setVelocity(away.multiply(speed).withY(getConfig().lift));
    int slowTicks = (int) Math.max(1L, byLevel(getConfig().slowMillisByLevel, level) / 50L);
    target.addEffect(EffectInstance.of(SLOWNESS, slowTicks, getConfig().slowAmplifier).withParticles(false));
    if (!FidelityKit.shock(player.location(), Math.max(1D, player.location().distance(target.location())), 0.6D, 6, player)) {
      fx(target.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .particle(Particles.POOF, 8, 0.3D, 0.1D, 0.3D, 0.05D, 0D);
    }
    return Outcome.lasting(target, slowTicks);
  }

  @ConfigDescription("A riposte throws the attacker back and slows it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "About how many blocks the attacker is thrown at levels 1, 2 and 3.", impact = "Higher values throw it farther.")
    double[] throwBlocksByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Push speed for each block of throw.", impact = "Higher values make each block of throw stronger.")
    double speedPerBlock = 0.35D;
    @ConfigDoc(value = "Upward lift of the throw.", impact = "Higher values toss the attacker higher.")
    double lift = 0.35D;
    @ConfigDoc(value = "How long the attacker is slowed at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep it slow longer.")
    long[] slowMillisByLevel = {1_000L, 2_000L, 3_000L};
    @ConfigDoc(value = "Slowness amplifier; 0 is Slowness I.", impact = "Higher values slow it more.")
    int slowAmplifier = 1;
  }
}
