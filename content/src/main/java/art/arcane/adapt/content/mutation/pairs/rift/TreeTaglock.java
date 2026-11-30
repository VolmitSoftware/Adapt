package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Rift leading Axes, third ability: sneak-hit a log with a plain ender pearl to tag it, and throwing that pearl fells
 * the tree from its trunk up as Timberfall does, the logs landing in your inventory.
 */
public final class TreeTaglock extends PairAbility<TreeTaglock.Config> {
  private static final String KIND = "tree";
  private static final Id AIR = Id.minecraft("air");
  private static final int HOTBAR = 9;

  public TreeTaglock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxLogsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void tag(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef log = e.clickedBlock();
    if (e.action() != InteractAction.LEFT_CLICK_BLOCK || log == null || !player.isSneaking()
        || !RiftTaglockMarks.isPlainPearl(player.inventory().mainHand()) || !AxeFelling.isWood(log.type())
        || getActiveLevel(player) <= 0) {
      return;
    }
    e.setCancelled(true);
    RiftTaglockMarks.tag(player, KIND, RiftTaglockMarks.block(log),
        Text.key(getLocalizationKey() + ".name").resolve(), RiftTaglockMarks.displayName(log.type()));
    fx(log.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.REVERSE_PORTAL, 10, 0, 0, 0, 0.35D, 0.03D)
        .sound(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.5F, 1.5F);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void toss(PlayerInteractEvent e) {
    ItemRef pearl = RiftTaglockMarks.thrown(e);
    String target = RiftTaglockMarks.target(pearl, KIND);
    if (target == null || e.useItem() == UseResult.DENY) {
      return;
    }
    e.setCancelled(true);
    PlayerRef player = e.player();
    BlockRef log = RiftTaglockMarks.block(player, target);
    if (log == null || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, log.center(), Mutations.farmed(log), new Toss(e.hand(), pearl, log));
  }

  @Override
  public Outcome run(BlockUse use) {
    Toss toss = context(Toss.class);
    PlayerRef player = use.player();
    if (toss == null || !AxeFelling.isWood(toss.log().type())) {
      return Outcome.MISSED;
    }
    BlockRef origin = toss.log();
    double range = getConfig().range;
    if (player.location().distanceSquared(origin.center()) > range * range || !canBlockBreak(player, origin.location())) {
      return Outcome.MISSED;
    }
    int maxLogs = byLevel(getConfig().maxLogsByLevel, use.level());
    BlockRef top = AxeFelling.trunkTop(this, origin, getConfig().trunkHeight);
    Set<BlockRef> logs = new LinkedHashSet<>();
    for (int y = origin.y(); y <= top.y() && logs.size() < maxLogs; y++) {
      logs.add(origin.world().blockAt(origin.x(), y, origin.z()));
    }
    if (logs.size() < maxLogs) {
      logs.addAll(AxeFelling.scanWood(this, player, origin, getConfig().radius, maxLogs - logs.size()));
    }
    if (!top.equals(origin) && logs.size() < maxLogs) {
      logs.addAll(AxeFelling.scanWood(this, player, top, getConfig().radius, maxLogs - logs.size()));
    }
    Id type = origin.type();
    ItemRef axe = axe(player);
    int felled = 0;
    for (BlockRef log : logs) {
      if (felled >= maxLogs) {
        break;
      }
      if (!log.type().equals(type) || !canBlockBreak(player, log.location())) {
        continue;
      }
      for (ItemRef drop : log.drops(axe, player)) {
        RiftTaglockMarks.give(player, drop);
      }
      log.setType(AIR, true);
      felled++;
    }
    if (felled == 0) {
      return Outcome.MISSED;
    }
    RiftTaglockMarks.spend(player, toss.hand(), toss.pearl());
    Loc chest = player.location().add(0D, 1.1D, 0D);
    fx(origin.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .column(Particles.REVERSE_PORTAL, Math.min(24, 4 + felled), 3D)
        .line(Particles.PORTAL, chest.x(), chest.y(), chest.z(), 12)
        .sound(Sounds.BLOCK_WOOD_BREAK, 0.9F, 0.7F);
    fx(player, FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.5F, 1.4F);
    return Outcome.INSTANT;
  }

  /** The axe in the off hand, else the first one on the hotbar, else an empty hand. */
  private static ItemRef axe(PlayerRef player) {
    ItemRef off = player.inventory().offHand();
    if (ItemKinds.isAxe(off)) {
      return off;
    }
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (ItemKinds.isAxe(item)) {
        return item;
      }
    }
    return AdaptApi.platform().host().items().empty();
  }

  private record Toss(Hand hand, ItemRef pearl, BlockRef log) {
  }

  @ConfigDescription("Tag a log with an ender pearl, then throw the pearl to fell the whole tree into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most logs one throw fells, at levels 1, 2 and 3.", impact = "Higher values fell bigger trees whole.")
    int[] maxLogsByLevel = {32, 64, 96};
    @ConfigDoc(value = "Farthest the tagged log can be when you throw the pearl, in blocks.", impact = "Higher values fell trees from farther away.")
    double range = 48D;
    @ConfigDoc(value = "Log search radius around the tagged log and the trunk top, in blocks.", impact = "Higher values reach farther branches but search more blocks.")
    int radius = 7;
    @ConfigDoc(value = "Tallest trunk followed up from the tagged log, in blocks.", impact = "Higher values fell taller trees to the top.")
    int trunkHeight = 32;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
