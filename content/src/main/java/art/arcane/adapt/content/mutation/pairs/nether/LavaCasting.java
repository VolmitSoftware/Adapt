package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/**
 * Nether leading Architect, first ability: every Architect build that pays through {@link ArchitectSupplyPayment} and
 * runs out of basalt or blackstone casts the rest from lava. Emptying one lava bucket buys a number of cast blocks kept
 * as a credit with the player; the block held as the build's pattern is kept in hand while lava can pay.
 */
public final class LavaCasting extends PairAbility<LavaCasting.Config> {
  private static final Id SOURCE = Id.adapt("nether/lava_casting");
  private static final Id LAVA_BUCKET = Id.minecraft("lava_bucket");
  private static final Id BUCKET = Id.minecraft("bucket");
  private static final Id EXTINGUISH = Id.minecraft("block.lava.extinguish");
  private static final Id BUCKET_EMPTY = Id.minecraft("item.bucket.empty_lava");
  private static final int CREDIT_BYTES = 4;
  private static final int COOL_TICKS = 16;

  private final MutationStore.PlayerSlot<Integer> credit = MutationStore.player(this, "lava_credit", DataCodecs.INT,
      CREDIT_BYTES);
  private final Map<UUID, Integer> cast = playerState();
  private Subscription placed = Subscription.NONE;

  public LavaCasting(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lava_bucket"));
  }

  @Override
  protected void onRuntimeActivated() {
    ArchitectSupplyPayment.addPatternSource(SOURCE, this::source);
    placed.cancel();
    placed = BuildBatches.onPlaced(this::placed);
  }

  @Override
  public void unregister() {
    ArchitectSupplyPayment.removeSource(SOURCE);
    placed.cancel();
    placed = Subscription.NONE;
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerBucketByLevel, level), 1);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Lava credits the player holds from buckets already emptied. */
  public int credits(PlayerRef player) {
    Integer left = credit.get(player);
    return left == null ? 0 : Math.max(0, left);
  }

  boolean castable(Id type) {
    return getConfig().castable.contains(type.toString());
  }

  private @Nullable BuildPayment source(PlayerRef player, ItemRef unit) {
    return castable(unit.type()) && getActiveLevel(player) > 0 ? new Cast(player) : null;
  }

  /** Empties one lava bucket the player carries into credits. */
  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    int slot = inventory.first(LAVA_BUCKET);
    ItemRef empty = AdaptApi.platform().host().items().create(BUCKET, 1);
    if (slot >= 0) {
      inventory.setItem(slot, empty);
    } else if (LAVA_BUCKET.equals(inventory.offHand().type())) {
      inventory.setOffHand(empty);
    } else {
      return Outcome.MISSED;
    }
    credit.set(player, credits(player) + Math.max(1, byLevel(getConfig().blocksPerBucketByLevel, use.level())));
    cue(player, new FxCue(NetherDeclarations.Cues.LAVA_CASTING, FxArgs.builder().flag("bucket", true).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.LAVA, 2, 0D, 0.9D, 0D, 0.15D, 0D)
            .sound(BUCKET_EMPTY, 0.6F, 1.1F));
    return Outcome.QUIET;
  }

  /** Takes one credit, emptying a bucket first when none is left; false when there is no lava to cast from. */
  private boolean spend(PlayerRef player) {
    if (credits(player) <= 0 && !fire(player, null, FxAnchors.hand(player, Hand.OFF_HAND), false)) {
      return false;
    }
    int left = credits(player);
    return left > 0 && credit.set(player, left - 1);
  }

  /** Show the cast blocks cooling after the build finishes. */
  private void placed(BuildBatch batch, BuildResult result) {
    PlayerRef player = batch.player();
    Integer count = cast.remove(player.uuid());
    if (count == null || count <= 0) {
      return;
    }
    List<BlockRef> laid = new ArrayList<>();
    List<BlockRef> blocks = result.blocks();
    for (int index = blocks.size() - 1; index >= 0 && laid.size() < count; index--) {
      if (castable(blocks.get(index).type())) {
        laid.addFirst(blocks.get(index));
      }
    }
    int shown = Math.min(laid.size(), Math.max(1, getConfig().cooledCuesPerBuild));
    for (int index = 0; index < shown; index++) {
      BlockRef block = laid.get(index * laid.size() / shown);
      int delay = index * Math.max(0, getConfig().cueStaggerTicks);
      cue(block.center(), new FxCue(NetherDeclarations.Cues.LAVA_CASTING, FxArgs.builder()
              .flag("bucket", false).integer("delay", delay).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> {
            fx.particle(Particles.LAVA, 1, 0D, 0.5D, 0D, 0.2D, 0D)
                .particle(Particles.WHITE_ASH, 3, 0D, 0.6D, 0D, 0.3D, 0.01D)
                .sound(EXTINGUISH, 0.2F, 1.3F);
            NetherChalk.packGlow(this, block.center(), player, PackLook.FLAME, SkillMaterial.NETHER_EMBER, 1.05D,
                COOL_TICKS);
          });
    }
  }

  /** One build's lava payment for a player; units it handed out and the build could not lay come back as credit. */
  private final class Cast implements BuildPayment {
    private final PlayerRef player;

    private Cast(PlayerRef player) {
      this.player = player;
    }

    @Override
    public @Nullable ItemRef take(ItemRef unit) {
      if (!castable(unit.type()) || getActiveLevel(player) <= 0 || !spend(player)) {
        return null;
      }
      cast.merge(player.uuid(), 1, Integer::sum);
      return unit.copyWithAmount(1);
    }

    @Override
    public boolean refundOnUndo(ItemRef taken) {
      return false;
    }

    @Override
    public void giveBack(ItemRef taken) {
      credit.set(player, credits(player) + 1);
      cast.computeIfPresent(player.uuid(), (UUID ignored, Integer count) -> count > 1 ? count - 1 : null);
    }
  }

  @ConfigDescription("Architect builds cast basalt and blackstone you have run out of from the lava buckets you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one emptied lava bucket casts, at levels 1, 2 and 3.", impact = "Higher values lay more blocks per bucket.")
    int[] blocksPerBucketByLevel = {16, 32, 64};
    @ConfigDoc(value = "Block ids a build may cast from lava. Keep to plain stone; anything rarer becomes free.", impact = "Adding blocks lets builds cast them from lava.")
    List<String> castable = new ArrayList<>(List.of("minecraft:basalt", "minecraft:smooth_basalt",
        "minecraft:polished_basalt", "minecraft:blackstone", "minecraft:polished_blackstone",
        "minecraft:polished_blackstone_bricks"));
    @ConfigDoc(value = "Most cast blocks one build shows cooling.", impact = "Higher values show more cooling blocks at some cost.")
    int cooledCuesPerBuild = 24;
    @ConfigDoc(value = "Ticks between the cooling of one shown block and the next.", impact = "Higher values spread the cooling out longer.")
    int cueStaggerTicks = 1;
  }
}
