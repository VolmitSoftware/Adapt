package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeStoneSkin;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulThorns;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * TragOul leading Pickaxe, second ability: Thorns hits back harder for each Stone Skin stack. A stack is a step of the
 * resistance Stone Skin grants while you mine.
 */
public final class StoneThorns extends PairAbility<StoneThorns.Config> {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id POINTED_DRIPSTONE = Id.minecraft("pointed_dripstone");
  private static final Id RESISTANCE = Id.minecraft("resistance");

  public StoneThorns(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pointed_dripstone"));
    requires(PickaxeStoneSkin.ID, CrimsonTide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().damagePerStack, 1), 1);
    statLore(v, Format.f(byLevel(getConfig().maxBonusByLevel, level), 1), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef attacker = ThornsHits.attacker(e);
    if (attacker != null && stacks(player) > 0 && ThornsHits.thorns(player) > 0D) {
      fire(player, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef attacker = use.target();
    int stacks = stacks(player);
    if (attacker == null || stacks <= 0 || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    double bonus = Math.min(byLevel(getConfig().maxBonusByLevel, use.level()), stacks * getConfig().damagePerStack);
    ThornsHits.strike(this, player, attacker, bonus);
    TragoulCues.play(this, attacker, TragOulDeclarations.CUE_STONE_THORNS, TragoulThorns.thornArgs(player, attacker, false),
        FxPriority.COMBAT, player, (FxEmitter fx) -> {
          dripstones(player, attacker);
          fx.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(STONE)), 6, 0D,
              attacker.height() * 0.55D, 0D, 0.25D, 0.05D);
        });
    return Outcome.INSTANT;
  }

  /** The plain look: three dripstone points set into the attacker's body on the defender's side for 6 ticks. */
  private void dripstones(PlayerRef player, LivingRef attacker) {
    Loc body = attacker.location().add(0D, attacker.height() * 0.55D, 0D);
    Vec3 toward = player.location().position().subtract(attacker.location().position()).withY(0D);
    Vec3 out = toward.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : toward.normalize();
    Vec3 side = new Vec3(-out.z(), 0D, out.x());
    DisplayRig rig = DisplayRig.open(this, body, 16D, 6, FxKind.AESTHETIC, player, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    ItemRef point = AdaptApi.platform().host().items().create(POINTED_DRIPSTONE, 1);
    Quat aim = DisplayRig.basis(side, Vec3.UP, out);
    Vec3 scale = new Vec3(0.45D, 0.45D, 0.45D);
    for (int i = -1; i <= 1; i++) {
      Vec3 at = out.multiply(0.3D).add(side.multiply(0.12D * i)).add(0D, i == 0 ? 0.08D : 0D, 0D);
      rig.item(point, new Transform(at, aim, scale, Quat.IDENTITY), Billboard.FIXED, null);
    }
    rig.reveal();
  }

  private static int stacks(PlayerRef player) {
    if (ThornsHits.level(player, PickaxeStoneSkin.ID) <= 0) {
      return 0;
    }
    EffectInstance resistance = player.effect(RESISTANCE);
    return resistance == null || resistance.ambient() ? 0 : resistance.amplifier() + 1;
  }

  @ConfigDescription("Thorns reflects more damage for each Stone Skin stack you hold.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Thorns damage added for each Stone Skin stack.", impact = "Higher values make mining before a fight pay off more.")
    double damagePerStack = 1D;
    @ConfigDoc(value = "Most Thorns damage the stacks add, at levels 1, 2 and 3.", impact = "Higher values let more stacks count.")
    double[] maxBonusByLevel = {2D, 3D, 4D};

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
