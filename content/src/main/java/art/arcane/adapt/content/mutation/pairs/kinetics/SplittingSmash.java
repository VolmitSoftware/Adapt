package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * Kinetics leading Axes, first ability: a smash with an axe in the off hand throws targets along your facing, sunders
 * their armor and knocks raised shields down.
 */
public final class SplittingSmash extends PairAbility<SplittingSmash.Config> {
  private static final Id CUE_SPLIT = Id.adapt("kinetics/splitting_smash");
  private static final Id SHIELD = Id.minecraft("shield");
  private final AxeSunderMarks sunder = new AxeSunderMarks(this, Id.of("adapt", "kinetics-splitting-sunder"),
      (LivingRef target) -> { }, (PlayerRef player) -> { });

  public SplittingSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wooden_axe"));
  }

  @Override
  public void unregister() {
    sunder.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stacksByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().shieldTicksByLevel, level) * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0 && ItemKinds.isAxe(p.inventory().offHand())) {
      fire(p, e.target(), p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    List<LivingRef> targets = KineticsKit.foes(this, p, p.location(), getConfig().radius, KineticsKit.MAX_CREATURES);
    Vec3 facing = p.location().direction().withY(0D);
    if (targets.isEmpty() || facing.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    Vec3 throwing = facing.normalize().multiply(getConfig().force).withY(getConfig().lift);
    ShockPort.current().shock(p.location(), new ShockSpec(getConfig().radius, 0.0D, 6, p).cone(facing.normalize(), 30D));
    int stacks = byLevel(getConfig().stacksByLevel, use.level());
    int shieldTicks = byLevel(getConfig().shieldTicksByLevel, use.level());
    for (LivingRef target : targets) {
      for (int i = 0; i < stacks; i++) {
        sunder.apply(p, target, getConfig().maxStacks, getConfig().shredPerStack, getConfig().toughnessRatio,
            getConfig().sunderTicks);
      }
      if (target instanceof PlayerRef blocker && blocker.isBlocking()) {
        blocker.setCooldown(SHIELD, Math.max(blocker.cooldownTicks(SHIELD), shieldTicks));
      }
      AdaptApi.scheduler().runEntity(target, () -> {
        if (target.isValid()) {
          target.setVelocity(target.velocity().multiply(0.1D).add(throwing));
        }
      }, 1L);
    }
    cue(p.location(), new FxCue(CUE_SPLIT, KineticsKit.args(this).number("dx", facing.normalize().x() * getConfig().radius)
        .number("dz", facing.normalize().z() * getConfig().radius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
      MotionRigs.sweep(this, p.location().add(0D, 0.5D, 0D), facing, 1.6D, 100D, Rgb.of(0xFFFFFF), 8, FxKind.AESTHETIC, p);
      fx.sound(Sounds.ITEM_SHIELD_BREAK, 0.6F, 0.8F);
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A mace smash with an axe in your off hand throws targets forward, sunders them and breaks shields.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sunder stacks each target takes at levels 1, 2 and 3.", impact = "Higher values strip more armor per smash.")
    int[] stacksByLevel = {1, 1, 2};
    @ConfigDoc(value = "Time a raised shield is knocked down at levels 1, 2 and 3, in ticks.", impact = "Higher values keep shields down longer.")
    int[] shieldTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Reach of the smash throw, in blocks.", impact = "Higher values throw targets farther from you.")
    double radius = 4D;
    @ConfigDoc(value = "Forward push on each target.", impact = "Higher values throw targets farther.")
    double force = 1.1D;
    @ConfigDoc(value = "Upward push on each target.", impact = "Higher values throw targets higher.")
    double lift = 0.3D;
    @ConfigDoc(value = "Armor taken per Sunder stack.", impact = "Higher values strip armor faster.")
    double shredPerStack = 1.5D;
    @ConfigDoc(value = "Toughness taken per stack, as a share of the armor taken.", impact = "Higher values strip toughness too.")
    double toughnessRatio = 0.5D;
    @ConfigDoc(value = "Most Sunder stacks one target can hold from this.", impact = "Higher values let repeat smashes strip more.")
    int maxStacks = 4;
    @ConfigDoc(value = "Time the sundered armor stays off, in ticks.", impact = "Higher values keep armor off longer.")
    int sunderTicks = 120;
  }
}
