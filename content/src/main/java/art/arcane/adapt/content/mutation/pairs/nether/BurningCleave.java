package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaRetort;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * Nether leading Axes, first ability: fight on fire and Magma Skin's ignite spreads to the mobs in your axe's cleave
 * cone, and burning targets take an extra layer of Sunder.
 */
public final class BurningCleave extends PairAbility<BurningCleave.Config> {
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> true);
  private final AxeSunderMarks sunder = new AxeSunderMarks(this, Id.of("adapt", "nether-burning-cleave"),
      (LivingRef target) -> { }, (PlayerRef attacker) -> { });

  public BurningCleave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().spreadByLevel, level), 1);
    statLore(v, "x" + Format.f(byLevel(getConfig().sunderMultiplierByLevel, level), 2), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!NetherMagmaRetort.isMelee(e.cause())) {
      return;
    }
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null || !NetherKit.burning(hit.attacker())) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef primary = use.target();
    if (primary == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    int ticks = NetherKit.magmaFireTicks(player);
    List<LivingRef> cone = arc.targets(player, primary, getConfig().radius, getConfig().halfArcDegrees,
        byLevel(getConfig().spreadByLevel, level), false, true);
    for (LivingRef target : cone) {
      NetherMagmaRetort.burn(target, ticks);
    }
    boolean sundered = false;
    if (NetherKit.burning(primary)) {
      double extra = getConfig().shredPerStack * (byLevel(getConfig().sunderMultiplierByLevel, level) - 1D);
      if (extra > 0D) {
        sunder.apply(player, primary, getConfig().maxStacks, extra, getConfig().toughnessShredRatio, getConfig().sunderTicks);
        sundered = true;
      }
    }
    if (cone.isEmpty() && !sundered) {
      return Outcome.MISSED;
    }
    FxCue sweep = new FxCue(NetherDeclarations.Cues.FLAME_SWEEP, FxArgs.builder()
        .number("yaw", player.location().yaw())
        .number("radius", getConfig().radius)
        .number("arc", getConfig().halfArcDegrees * 2D)
        .build());
    double yaw = Math.toRadians(player.location().yaw());
    Vec3 facing = new Vec3(-Math.sin(yaw), 0D, Math.cos(yaw));
    cue(primary.location().add(0D, 1D, 0D), sweep, FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      ElementLooks.slashRig(this, primary.location().add(0D, 1D, 0D), facing, Vec3.UP, getConfig().radius,
          getConfig().halfArcDegrees * 0.6D, 8, new Rgb(255, 154, 60), FxKind.AESTHETIC, player);
      fx.sound(Sounds.ENTITY_BLAZE_SHOOT, 0.4F, 1.2F);
    });

    return Outcome.INSTANT;
  }

  @ConfigDescription("While burning, axe hits spread fire through the cleave cone and sunder burning targets harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most mobs in the cone your fire spreads to, at levels 1, 2 and 3.", impact = "Higher values set more of a crowd alight.")
    int[] spreadByLevel = {2, 3, 4};
    @ConfigDoc(value = "How strongly Sunder strips a burning target, at levels 1, 2 and 3; 1 adds nothing.", impact = "Higher values strip more armor from burning targets.")
    double[] sunderMultiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Reach of the cone in blocks.", impact = "Higher values catch mobs further away.")
    double radius = 3.5D;
    @ConfigDoc(value = "Half the cone's width in degrees.", impact = "Higher values catch mobs further to the side.")
    double halfArcDegrees = 45D;
    @ConfigDoc(value = "Armor one Sunder layer strips before the multiplier.", impact = "Higher values make the extra layer strip more.")
    double shredPerStack = 1D;
    @ConfigDoc(value = "Toughness stripped per point of armor stripped.", impact = "Higher values also strip more toughness.")
    double toughnessShredRatio = 0.5D;
    @ConfigDoc(value = "Most extra layers one target carries.", impact = "Higher values let the extra Sunder stack further.")
    int maxStacks = 4;
    @ConfigDoc(value = "How long the extra layers last, in ticks.", impact = "Higher values keep armor stripped longer.")
    int sunderTicks = 100;
  }
}
