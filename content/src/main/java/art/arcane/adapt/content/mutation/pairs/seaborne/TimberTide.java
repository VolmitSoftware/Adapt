package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Seaborne leading Axes, second ability: a thrown trident that strikes a natural log fells the whole tree as the best
 * axe on the hotbar would, wearing it per log, and the logs fly back to the thrower.
 */
public final class TimberTide extends PairAbility<TimberTide.Config> {
  private static final int HOTBAR = 9;

  /** One felling in progress: the logs left to break, the axe slot and where the logs fell from. */
  private record Felling(PlayerRef player, int slot, Loc from, List<BlockRef> queue) {
  }

  public TimberTide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mangrove_log"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().logsByLevel, level), 1);
    statLore(v, Format.duration(cooldownMillis(level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.projectile());
    BlockRef hit = e.hitBlock();
    if (player == null || hit == null || getActiveLevel(player) <= 0 || !log(hit) || XpProvenance.wasPlaced(hit)
        || !canBlockBreak(player, hit.location())) {
      return;
    }
    fire(player, null, hit.center(), Mutations.farmed(hit), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    int slot = bestAxe(player);
    if (e == null || e.hitBlock() == null || slot < 0) {
      return Outcome.MISSED;
    }
    BlockRef origin = e.hitBlock();
    Set<BlockRef> tree = AxeFelling.scanWood(this, player, origin, getConfig().radius, byLevel(getConfig().logsByLevel, use.level()));
    List<BlockRef> queue = new ArrayList<>();
    for (BlockRef block : tree) {
      if (!XpProvenance.wasPlaced(block)) {
        queue.add(block);
      }
    }
    if (queue.isEmpty()) {
      return Outcome.MISSED;
    }
    queue.sort(Comparator.comparingInt(BlockRef::y).reversed());
    Loc from = origin.center();
    cueFelling(player, origin, queue);
    cut(new Felling(player, slot, from, queue));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** Breaks up to a batch of the queue now and the rest on the following ticks, handing the thrower what fell. */
  private void cut(Felling felling) {
    PlayerRef player = felling.player();
    PlayerInventoryRef inventory = player.inventory();
    ItemRef axe = inventory.item(felling.slot());
    if (!player.isOnline() || axe == null || axe.isEmpty() || !ItemKinds.isAxe(axe) || felling.queue().isEmpty()) {
      return;
    }
    int batch = Math.max(1, getConfig().logsPerTick);
    List<BlockRef> now = new ArrayList<>(felling.queue().subList(0, Math.min(batch, felling.queue().size())));
    felling.queue().subList(0, now.size()).clear();
    List<ItemRef> drops = BonusBreaks.collectDrops(player, () -> {
      for (BlockRef block : now) {
        if (!BonusBreaks.canCharge(axe, getConfig().wearPerLog)) {
          felling.queue().clear();
          return;
        }
        if (log(block) && !XpProvenance.wasPlaced(block) && canBlockBreak(player, block.location())
            && (!AdaptApi.scheduler().isRegionized() || AdaptApi.scheduler().owns(block.location()))) {
          BonusBreaks.breakBlockWith(player, block, axe, getConfig().wearPerLog, BonusBreaks.Drops.RETURN);
        }
      }
    });
    inventory.setItem(felling.slot(), axe);
    bring(player, felling.from(), drops);
    if (!felling.queue().isEmpty()) {
      AdaptApi.scheduler().runEntity(player, () -> cut(felling), 1L);
    }
  }

  /** Puts the drops with the player in whole stacks, each flying from the tree. */
  private void bring(PlayerRef player, Loc from, List<ItemRef> drops) {
    List<ItemRef> stacks = new ArrayList<>();
    for (ItemRef drop : drops) {
      if (drop == null || drop.isEmpty()) {
        continue;
      }
      ItemRef open = null;
      for (ItemRef stack : stacks) {
        if (stack.isSimilar(drop) && stack.amount() + drop.amount() <= stack.maxStackSize()) {
          open = stack;
          break;
        }
      }
      if (open == null) {
        stacks.add(drop.copy());
      } else {
        open.setAmount(open.amount() + drop.amount());
      }
    }
    for (ItemRef stack : stacks) {
      SeaborneKit.flyInto(this, player, stack, from, FlyInSpec.SINGLE);
    }
  }

  private void cueFelling(PlayerRef player, BlockRef origin, List<BlockRef> logs) {
    int top = origin.y();
    int bottom = origin.y();
    for (BlockRef block : logs) {
      top = Math.max(top, block.y());
      bottom = Math.min(bottom, block.y());
    }
    FxArgs args = FxArgs.builder().id("block", origin.type()).number("height", top - bottom + 1D).build();
    cue(origin.center(), new FxCue(SeaborneDeclarations.Cues.TIMBER_TIDE, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(origin.state()), 12, 0D, 0D, 0D, 0.35D, 0.1D)
            .sound(Sounds.BLOCK_WOOD_BREAK, 0.8F, 0.8F));
  }

  private static boolean log(BlockRef block) {
    Id type = block.type();
    return ItemKinds.isLog(type) && !type.path().startsWith("stripped_");
  }

  /** The hotbar slot of the axe with the most durability left, else -1. */
  static int bestAxe(PlayerRef player) {
    int best = -1;
    int left = -1;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item == null || item.isEmpty() || !ItemKinds.isAxe(item)) {
        continue;
      }
      int remaining = item.maxDamage() <= 0 || item.isUnbreakable() ? Integer.MAX_VALUE : item.maxDamage() - item.damage();
      if (remaining > left) {
        best = slot;
        left = remaining;
      }
    }
    return best;
  }

  @ConfigDescription("A thrown trident that strikes a natural tree trunk fells the tree as your best hotbar axe would, and the logs come back to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most logs one felling breaks at levels 1, 2 and 3.", impact = "Higher values fell bigger trees and wear the axe more.")
    int[] logsByLevel = {48, 96, 160};
    @ConfigDoc(value = "Farthest a log may lie from the struck one and still fall, in blocks.", impact = "Higher values reach wider crowns and branches.")
    int radius = 24;
    @ConfigDoc(value = "Logs broken each tick while a tree comes down.", impact = "Higher values drop a tree sooner at more cost per tick.")
    int logsPerTick = 32;
    @ConfigDoc(value = "Axe durability spent for each log felled.", impact = "Higher values wear the axe faster.")
    int wearPerLog = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
