package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Ranged, second ability: your arrows stuck in farmland pulse growth around them for a while, paid
 * from your food as the growth aura is.
 */
public final class SeededArrows extends PairAbility<SeededArrows.Config> {
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));
  private static final int PULSE_TICKS = 20;

  public SeededArrows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
    requires(HerbalismGrowthAura.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().pulseMillisByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    ProjectileRef arrow = e.projectile();
    BlockRef block = e.hitBlock();
    if (block == null || !FARMLAND.equals(block.type()) || !ARROWS.contains(arrow.type())
        || !(arrow.shooter() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || HerbalismParts.level(HerbalismGrowthAura.ID, player) <= 0) {
      return;
    }
    fire(player, null, block.center(), false, new Stuck(arrow, block));
  }

  @Override
  public Outcome run(BlockUse use) {
    Stuck stuck = context(Stuck.class);
    if (stuck == null) {
      return Outcome.MISSED;
    }
    int pulses = (int) Math.max(1L, byLevel(getConfig().pulseMillisByLevel, use.level()) / (PULSE_TICKS * 50L));
    int radius = (int) Math.round(byLevel(getConfig().radiusByLevel, use.level()));
    pulse(use.player(), stuck, radius, pulses);
    HerbalismFidelity.layer(stuck.arrow(), "leaf_tuft", null, pulses * PULSE_TICKS);
    AnchorPort anchors = AnchorPort.current();
    if (anchors.available()) {
      anchors.place(stuck.block().center(), new AnchorSpec(getId(), stuck.arrow().uuid().toString(),
          new FxCue(HerbalismFidelity.cueId("leaf_tuft"), FxArgs.builder().integer("radius", radius).build()),
          pulses * PULSE_TICKS, true));
    }
    return Outcome.lasting(use.player(), pulses * PULSE_TICKS);
  }

  private void pulse(PlayerRef player, Stuck stuck, int radius, int left) {
    if (left <= 0 || !player.isOnline() || !stuck.arrow().isValid() || !FARMLAND.equals(stuck.block().type())) {
      return;
    }
    List<BlockRef> crops = new ArrayList<>();
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        for (int dy = 0; dy <= 1; dy++) {
          BlockRef crop = stuck.block().relative(dx, dy, dz);
          BlockStateRef state = crop.state();
          if (state.age() >= 0 && state.age() < state.maxAge()) {
            crops.add(crop);
          }
        }
      }
    }
    int grown = 0;
    while (!crops.isEmpty() && grown < getConfig().cropsPerPulse) {
      BlockRef crop = crops.remove(ThreadLocalRandom.current().nextInt(crops.size()));
      if (!HerbalismG3Parts.payFood(player, getConfig().foodPerStage, getConfig().foodFloor)) {
        break;
      }
      grown += HerbalismParts.grow(this, player, crop, 1);
    }
    if (grown > 0) {
      HerbalismFidelity.cue(this, stuck.block().center().add(0D, 0.6D, 0D), "arrow_pulse",
          FxArgs.builder().number("radius", radius).build(), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> NatureLooks.sproutsRig(this, stuck.block().center().add(0D, 0.5D, 0D), radius * 0.5D, radius, 14,
              NatureLooks.GRASS, FxKind.AESTHETIC, player));
    }
    AdaptApi.scheduler().runAt(stuck.block().location(), () -> pulse(player, stuck, radius, left - 1), PULSE_TICKS);
  }

  private record Stuck(ProjectileRef arrow, BlockRef block) {
  }

  @ConfigDescription("Your arrows stuck in farmland pulse growth around them for a while, paid from your food.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of each pulse around the arrow at levels 1, 2 and 3, in blocks.", impact = "Higher values grow more of the field.")
    double[] radiusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How long the arrow keeps pulsing at levels 1, 2 and 3, in milliseconds.", impact = "Higher values grow more per arrow.")
    long[] pulseMillisByLevel = {10_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Most crops one pulse grows a stage.", impact = "Higher values grow faster and cost more food.")
    int cropsPerPulse = 3;
    @ConfigDoc(value = "Food each grown stage costs.", impact = "Higher values make the arrows hungrier.")
    double foodPerStage = 0.25D;
    @ConfigDoc(value = "Food level the cost never takes you under.", impact = "Higher values keep more food in reserve.")
    int foodFloor = 10;
  }
}
