package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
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
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Pickaxe, third ability: breaking stone with a pickaxe hardens your skin, and breaking into a sprint
 * soon after keeps that Resistance going for a while, so you leave a cave fight armored.
 */
public final class QuarryLegs extends PairAbility<QuarryLegs.Config> {
  private static final Id CUE_SHEEN = Id.adapt("agility/quarry_legs");
  private static final Id LAYER_SHEEN = LayerLook.declare(Id.adapt("agility/stone_sheen"), LayerLook.tint(Id.minecraft("stone"), 0xCCB0B0B0));
  private static final Rgb STONE = new Rgb(128, 128, 132);
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private final Map<UUID, Long> brokeAt = playerState();

  public QuarryLegs(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && ItemKinds.isPickaxe(player.inventory().mainHand())
        && e.block().hardness() >= getConfig().stoneHardness) {
      brokeAt.put(player.uuid(), AgilityMoves.now());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSprintEvent e) {
    PlayerRef player = e.player();
    Long at = brokeAt.get(player.uuid());
    if (e.isSprinting() && at != null && AgilityMoves.now() - at <= getConfig().graceTicks && getActiveLevel(player) > 0) {
      brokeAt.remove(player.uuid());
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) byLevel(getConfig().holdTicksByLevel, use.level());
    player.addEffect(EffectInstance.of(RESISTANCE, ticks, 0));
    if (LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(LAYER_SHEEN).tint(STONE).forTicks(ticks));
    }
    cue(player.location(), AgilityMoves.cue(CUE_SHEEN, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      MotionRigs.plating(this, player.location(), Id.minecraft("stone"), false, 16, FxKind.AESTHETIC, player);
      fx.sound(Sounds.BLOCK_DEEPSLATE_PLACE, 0.6F, 0.9F);
    });
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Sprinting off soon after mining stone keeps Resistance on you for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of Resistance the sprint keeps at levels 1, 2 and 3.", impact = "Higher values keep you armored longer.")
    long[] holdTicksByLevel = {80L, 120L, 160L};
    @ConfigDoc(value = "Ticks after the last break a sprint still counts.", impact = "Higher values allow a slower getaway.")
    long graceTicks = 60L;
    @ConfigDoc(value = "Least block hardness that counts as stone.", impact = "Higher values count only tougher rock.")
    double stoneHardness = 1.5D;
  }
}
