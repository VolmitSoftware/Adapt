package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedBatteringCharge;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Pickaxes leading Unarmed, third ability: a sprinting bare-hand hit spends your Stone Skin stacks, live or banked from
 * the last few seconds of mining, on a Battering Charge that throws the target further for each stack.
 */
public final class RockslideCharge extends PairAbility<RockslideCharge.Config> {
  private static final Id BATTERING_CHARGE = Id.adapt("unarmed/battering_charge");
  private static final Id RESISTANCE = Id.minecraft("resistance");

  public RockslideCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gravel"));
    requires(PickaxeSignals.STONE_SKIN, BATTERING_CHARGE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksPerStackByLevel, level), 1), 1);
    statLore(v, getConfig().maxStacks, 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      StoneSkinBank.record(e);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !player.isSprinting() || !player.inventory().mainHand().isEmpty()
        || getActiveLevel(player) <= 0 || stacks(player) <= 0
        || PickaxeSignals.active(BATTERING_CHARGE, player) == null) {
      return;
    }
    fire(player, e.entity(), e.entity().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (use.target() == null) {
      return Outcome.MISSED;
    }
    int stacks = Math.min(getConfig().maxStacks, stacks(player));
    if (stacks <= 0) {
      return Outcome.MISSED;
    }
    StoneSkinBank.clear(player);
    player.removeEffect(RESISTANCE);
    if (Declarations.registered()) {
      player.removeEffect(AdaptIds.Effects.STONE_SKIN);
    }
    double blocks = stacks * byLevel(getConfig().blocksPerStackByLevel, use.level());
    UnarmedBatteringCharge.shove(player, use.target(), Math.min(getConfig().maxSpeed, blocks * getConfig().speedPerBlock));
    FxAttach trail = Fx.attach(this, use.target(), new FxCue(PickaxesDeclarations.CUE_ROCKSLIDE, FxArgs.builder()
        .integer("stacks", stacks).build()), FxKind.AESTHETIC, player);
    AdaptApi.scheduler().runEntity(player, trail::end, 10L + stacks * 4L);
    cue(use.target().location(), new FxCue(PickaxesDeclarations.CUE_ROCKSLIDE_IMPACT, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.CLOUD, 10, 0, 0.2D, 0, 0.4D, 0.05D)
        .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 0.7F));
    return Outcome.INSTANT;
  }

  private int stacks(PlayerRef player) {
    return Math.max(PickaxeSignals.stoneSkinStacks(player), StoneSkinBank.tier(player, getConfig().bankMillis));
  }

  @ConfigDescription("A sprinting bare-hand hit spends your Stone Skin stacks, live or banked from recent mining, to throw the target further.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of throw per Stone Skin stack at levels 1, 2 and 3.", impact = "Higher values throw targets farther.")
    double[] blocksPerStackByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Most Stone Skin stacks one hit spends.", impact = "Higher values allow bigger throws.")
    int maxStacks = 4;
    @ConfigDoc(value = "Push speed per block of throw.", impact = "Higher values throw farther for the same stacks.")
    double speedPerBlock = 0.3D;
    @ConfigDoc(value = "Highest push speed one hit gives.", impact = "Higher values allow wilder throws.")
    double maxSpeed = 2.5D;
    @ConfigDoc(value = "Milliseconds a Stone Skin tier from natural stone mining stays banked for the punch.",
        impact = "Higher values leave more time between mining and the punch.")
    long bankMillis = 10_000L;
  }
}
