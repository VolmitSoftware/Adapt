package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Architect, second ability: an Efficiency book applied to your Chalk Wand widens Builder's Wand
 * faces and speeds up and enlarges Chalk Line fills, to bigger sizes at higher levels.
 */
public final class WideScript extends PairAbility<WideScript.Config> {
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final Set<Id> BUILDERS = Set.of(ArchitectPlacement.ID, MasterBuilder.ID, ArchitectChalkLine.ID);

  private final Map<UUID, Reading> readings = new ConcurrentHashMap<>();
  private Subscription rule = Subscription.NONE;
  private Subscription scale = Subscription.NONE;
  private Subscription placedHook = Subscription.NONE;

  public WideScript(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int width = byLevel(getConfig().faceCapByLevel, level);
    statLore(v, width + "x" + width, 1);
    statLore(v, byLevel(getConfig().fillSpeedByLevel, level), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    rule = EnchantingBooks.allowApply(getId(), new EnchantingBooks.ApplyRule() {
      @Override
      public boolean allows(PlayerRef player, ItemRef item, Id enchantment) {
        return EFFICIENCY.equals(enchantment) && getActiveLevel(player) > 0 && ChalkWandItem.read(item) != null;
      }
    });
    scale = MasterBuilder.contributeScale(getId(), new MasterBuilder.Scale() {
      @Override
      public int faceSize(PlayerRef player, int base) {
        return reach(player, base);
      }

      @Override
      public double fillSpeed(PlayerRef player, double base) {
        return speed(player, base);
      }

      @Override
      public int fillLimit(PlayerRef player, int base) {
        return limit(player, base);
      }
    });
    placedHook = BuildBatches.onPlaced(this::placed);
  }

  @Override
  public void unregister() {
    rule.cancel();
    scale.cancel();
    placedHook.cancel();
    rule = Subscription.NONE;
    scale = Subscription.NONE;
    placedHook = Subscription.NONE;
    super.unregister();
  }

  /** The face reach from the aimed block, in blocks, for a face whose own reach is {@code base}. */
  int reach(PlayerRef player, int base) {
    int steps = steps(player);
    if (steps <= 0) {
      return base;
    }
    int width = 2 * base + 1 + 2 * getConfig().blocksPerSidePerTwoLevels * steps;
    width = Math.min(width, byLevel(getConfig().faceCapByLevel, getActiveLevel(player)));
    return Math.max(base, (width - 1) / 2);
  }

  /** Chalk fill blocks per tick for a fill whose own pace is {@code base}. */
  double speed(PlayerRef player, double base) {
    return steps(player) <= 0 ? base : base * byLevel(getConfig().fillSpeedByLevel, getActiveLevel(player));
  }

  /** Chalk fill block limit for a fill whose own limit is {@code base}. */
  int limit(PlayerRef player, int base) {
    int steps = steps(player);
    if (steps <= 0) {
      return base;
    }
    int allowed = byLevel(getConfig().fillStepCapByLevel, getActiveLevel(player));
    return (int) Math.round(base * (1D + getConfig().fillLimitPerStep * Math.min(steps, allowed)));
  }

  /** How many two-level Efficiency steps the player's best Chalk Wand gives, at least one with any Efficiency; 0 without the ability or an enchanted wand. */
  private int steps(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return 0;
    }
    int efficiency = efficiency(player);
    return efficiency <= 0 ? 0 : Math.max(1, efficiency / 2);
  }

  private int efficiency(PlayerRef player) {
    long now = AdaptApi.clock().millis();
    Reading cached = readings.get(player.uuid());
    if (cached != null && now - cached.at() < getConfig().scanMillis) {
      return cached.efficiency();
    }
    int best = 0;
    for (int slot = 0; slot < player.inventory().size(); slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && !item.isEmpty() && ChalkWandItem.read(item) != null) {
        best = Math.max(best, item.enchantmentLevel(EFFICIENCY));
      }
    }
    readings.put(player.uuid(), new Reading(now, best));
    return best;
  }

  private record Reading(long at, int efficiency) {
  }

  private record Laid(List<BlockRef> blocks) {
  }

  private void placed(BuildBatch batch, BuildResult result) {
    PlayerRef player = batch.player();
    if (!isRuntimeRegistered() || !BUILDERS.contains(batch.owner().getId()) || result.blocks().isEmpty()
        || steps(player) <= 0) {
      return;
    }
    fire(player, null, result.blocks().get(0).center(), false, new Laid(result.blocks()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Laid laid = context(Laid.class);
    if (laid == null) {
      return Outcome.MISSED;
    }
    BlockRef first = laid.blocks().get(0);
    int[] lo = {first.x(), first.y(), first.z()};
    int[] hi = {first.x(), first.y(), first.z()};
    for (BlockRef block : laid.blocks()) {
      lo[0] = Math.min(lo[0], block.x());
      lo[1] = Math.min(lo[1], block.y());
      lo[2] = Math.min(lo[2], block.z());
      hi[0] = Math.max(hi[0], block.x());
      hi[1] = Math.max(hi[1], block.y());
      hi[2] = Math.max(hi[2], block.z());
    }
    Loc centre = first.center().add((lo[0] + hi[0]) / 2D - first.x(), (lo[1] + hi[1]) / 2D - first.y(), (lo[2] + hi[2]) / 2D - first.z());
    Vec3 half = new Vec3((hi[0] - lo[0] + 1) / 2D, (hi[1] - lo[1] + 1) / 2D, (hi[2] - lo[2] + 1) / 2D);
    EnchantingCues.play(this, centre, EnchantingDeclarations.CUE_WIDE_SCRIPT,
        FxArgs.builder().vector("half", half).build(), FxPriority.AMBIENT, use.player(),
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 8, half.x(), half.y(), half.z(), 0.3D, 0.05D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.15F, 1.4F));
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    readings.remove(e.player().uuid());
  }

  @ConfigDescription("Efficiency on your Chalk Wand widens builder's wand faces and speeds up chalk fills.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks added to each side of a wand face for every two Efficiency levels; any Efficiency counts as one step.", impact = "Higher values grow faces faster per Efficiency level.")
    int blocksPerSidePerTwoLevels = 2;
    @ConfigDoc(value = "Widest a wand face grows at levels 1, 2 and 3, in blocks across.", impact = "Higher values allow bigger faces.")
    int[] faceCapByLevel = {9, 11, 13};
    @ConfigDoc(value = "Most Efficiency steps that count toward a chalk fill's block limit at levels 1, 2 and 3.", impact = "Higher values let fills cover more area.")
    int[] fillStepCapByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks per tick multiplier on chalk fills at levels 1, 2 and 3.", impact = "Higher values lay chalk fills faster; the server's build cap still applies.")
    double[] fillSpeedByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Share added to a chalk fill's block limit for each width step the face cap allows.", impact = "Higher values let fills cover more area.")
    double fillLimitPerStep = 0.5D;
    @ConfigDoc(value = "How long a read of the Efficiency on the player's Chalk Wands is reused, in milliseconds.", impact = "Lower values notice a changed wand sooner at some cost.")
    long scanMillis = 250L;
  }
}
