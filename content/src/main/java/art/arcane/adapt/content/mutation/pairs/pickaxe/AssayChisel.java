package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pickaxes leading Discovery, third ability: tapping an ore with Ore Chisel reads the vein behind it, so the rest of
 * the vein glows for you a while and the action bar says how many blocks it holds.
 */
public final class AssayChisel extends PairAbility<AssayChisel.Config> {
  private Subscription key = Subscription.NONE;

  public AssayChisel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().glowTicksByLevel, level) * 50L, 0), 1);
    statLore(v, byLevel(getConfig().maxBlocksByLevel, level), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    key = BindingRoute.on(this, PickaxesDeclarations.Bindings.CHISEL, (PlayerRef player) -> pressed(player, player.targetBlock(5)));
  }

  @Override
  public void unregister() {
    key.cancel();
    key = Subscription.NONE;
    super.unregister();
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (!BindingRoute.vanilla(e.player(), PickaxesDeclarations.Bindings.CHISEL) || e.action() != InteractAction.RIGHT_CLICK_BLOCK
        || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return;
    }
    pressed(e.player(), e.clickedBlock());
  }

  private void pressed(PlayerRef player, @Nullable BlockRef ore) {
    if (!player.isOnline() || ore == null || !PickaxeVein.isOre(ore.type()) || getActiveLevel(player) <= 0
        || !PickaxeSignals.chiselKey(player)) {
      return;
    }
    fire(player, null, ore.location(), false, ore);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef origin = context(BlockRef.class);
    if (origin == null || !PickaxeVein.isOre(origin.type())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<BlockRef> vein = vein(origin, byLevel(getConfig().maxBlocksByLevel, use.level()));
    int ticks = byLevel(getConfig().glowTicksByLevel, use.level());
    for (BlockRef block : vein) {
      PickaxeQuarrySense.showOre(this, player, block.location(), block.type(), PickaxeQuarrySense.oreColor(block.type()), ticks);
    }
    player.sendActionBar(Text.key(PairMessages.signatureKey(getSlot()) + ".count").with("count", vein.size() + 1)
        .resolve(player));
    return Outcome.INSTANT;
  }

  /** The blocks of {@code origin}'s vein joined to it, up to {@code limit}, without the origin. */
  static List<BlockRef> vein(BlockRef origin, int limit) {
    Id family = PickaxeVein.veinFamily(origin.type());
    List<BlockRef> found = new ArrayList<>();
    Set<BlockRef> seen = new HashSet<>();
    Deque<BlockRef> queue = new ArrayDeque<>();
    queue.add(origin);
    seen.add(origin);
    while (!queue.isEmpty() && found.size() < limit) {
      BlockRef current = queue.poll();
      for (int x = -1; x <= 1 && found.size() < limit; x++) {
        for (int y = -1; y <= 1 && found.size() < limit; y++) {
          for (int z = -1; z <= 1 && found.size() < limit; z++) {
            BlockRef next = current.relative(x, y, z);
            if (seen.add(next) && PickaxeVein.veinFamily(next.type()).equals(family)) {
              found.add(next);
              queue.add(next);
            }
          }
        }
      }
    }
    return found;
  }

  @ConfigDescription("An Ore Chisel chip lights up the rest of the vein and counts its blocks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the vein glows at levels 1, 2 and 3.", impact = "Higher values keep it lit longer.")
    int[] glowTicksByLevel = {200, 300, 400};
    @ConfigDoc(value = "Most vein blocks read at levels 1, 2 and 3.", impact = "Higher values read bigger veins.")
    int[] maxBlocksByLevel = {16, 32, 64};

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 3_000L, 3_000L};
    }
  }
}
