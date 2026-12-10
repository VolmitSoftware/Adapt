package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Discovery, second ability: Armor-Up reads the ground as World Armor does, so sprinting among stone
 * adds armor on top of the plating, and that armor lingers longer once you stop.
 */
public final class StoneStride extends PairAbility<StoneStride.Config> {
  private static final Id CUE_STONE = Id.adapt("agility/stone_stride");
  private static final Rgb STONE = new Rgb(126, 126, 130);
  private static final String SLOT = "stone-stride";
  private static final int[][] SAMPLES = {
      {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1},
      {0, -1, 0}, {1, -1, 0}, {-1, -1, 0}, {0, -1, 1}, {0, -1, -1}, {0, 2, 0}, {1, 2, 0}, {-1, 2, 0}
  };
  private final Map<UUID, Long> sampledAt = playerState();
  private final Map<UUID, Boolean> armored = playerState();

  public StoneStride(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxArmorByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().slowerDrainByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    long now = AgilityMoves.now();
    if (!player.isSprinting() || player.vehicle() != null
        || now - sampledAt.getOrDefault(id, Long.MIN_VALUE / 2) < getConfig().sampleTicks) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || AgilityMoves.armorUpArmor(player) <= 0D) {
      return;
    }
    sampledAt.put(id, now);
    double share = hardShare(player);
    double armor = byLevel(getConfig().maxArmorByLevel, level) * share;
    if (armor >= 0.5D && LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(AgilityMotionIds.LAYER_WIND_PLATES).tint(STONE)
          .value((int) Math.round(share * 100D)).forTicks((int) getConfig().sampleTicks * 2));
    }
    if (armor < 0.5D) {
      armored.remove(id);
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.ARMOR);
      return;
    }
    long hold = Math.round(getConfig().holdTicks * (1D + byLevel(getConfig().slowerDrainByLevel, level)));
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ARMOR, armor,
        AttributeOperation.ADD_VALUE, hold);
    if (armored.put(id, true) == null) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    cue(player, AgilityMoves.cue(CUE_STONE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> MotionRigs.plating(this, player.location(), Id.minecraft("stone"), false, 14, FxKind.AESTHETIC, player));
    return Outcome.INSTANT;
  }

  /** The share of the blocks around the player that are hard, stone or harder. */
  private double hardShare(PlayerRef player) {
    BlockRef base = player.world().blockAt(player.location());
    int hard = 0;
    for (int[] offset : SAMPLES) {
      if (base.relative(offset[0], offset[1], offset[2]).hardness() >= getConfig().hardness) {
        hard++;
      }
    }
    return (double) hard / SAMPLES.length;
  }

  @ConfigDescription("Sprinting among hard blocks adds armor on top of Armor-Up, and it lingers once you stop.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor added when every sampled block around you is hard, at levels 1, 2 and 3.", impact = "Higher values armor you more underground.")
    double[] maxArmorByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How much longer the added armor lingers after the sprint at levels 1, 2 and 3, as a share.", impact = "Higher values keep the armor longer after you stop.")
    double[] slowerDrainByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Ticks the added armor lingers after the last sample at no bonus.", impact = "Higher values keep it longer.")
    long holdTicks = 100L;
    @ConfigDoc(value = "Ticks between ground samples while you sprint.", impact = "Lower values follow the ground closer but cost more.")
    long sampleTicks = 10L;
    @ConfigDoc(value = "Least block hardness that counts as hard; stone is 1.5.", impact = "Higher values count only tougher blocks.")
    double hardness = 1.5D;
  }
}
