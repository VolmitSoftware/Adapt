package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeDeepCore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeHardening;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

/** What the Pickaxes abilities read from the pickaxe originals they build on, without touching those originals. */
final class PickaxeSignals {
  private static final int XP_FLIGHT_TICKS = 12;
  static final Id VEINMINER = Id.adapt("pickaxe/veinminer");
  static final Id TUNNEL_BORE = Id.adapt("pickaxe/tunnel_bore");
  static final Id UNBREAKABLE_PACT = Id.adapt("pickaxe/unbreakable_pact");
  static final Id REPAIR_RHYTHM = Id.adapt("pickaxe/repair_rhythm");
  static final Id STONE_SKIN = Id.adapt("pickaxe/stone_skin");
  static final Id QUARRY_SENSE = Id.adapt("pickaxe/quarry_sense");
  static final Id ORE_CHISEL = Id.adapt("pickaxe/chisel");
  static final Id AUTOSMELT = Id.adapt("pickaxe/autosmelt");
  static final Id OBSIDIAN_RUSH = Id.adapt("pickaxe/obsidian_rush");
  static final Id DROP_TO_INVENTORY = Id.adapt("pickaxe/drop_to_inventory");
  static final Id SILK_SPAWNER = Id.adapt("pickaxe/silk_spawner");
  static final Id ETERNAL_PICK = Id.adapt("pickaxe/upgrade/eternal_pick");
  static final Id EARTHSHAKER = Id.adapt("pickaxe/upgrade/earthshaker");
  static final Id MOTHERLODE = Id.adapt("pickaxe/upgrade/motherlode");
  static final String REPAIR_RHYTHM_STAT = "pickaxe.repair-rhythm.durability-restored";
  static final String ETERNAL_PICK_STAT = "pickaxe.eternal-pick.durability-restored";
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final int MAX_SCAN_SAMPLES = 2048;
  /** Natural rock a pickaxe mines, its ores included. Callers still refuse {@link Mutations#farmed} blocks. */
  static final Set<Id> NATURAL_ROCK = naturalRock();
  private static final Map<UUID, Long> LAST_MINED = new ConcurrentHashMap<>();

  /**
   * Flies {@code experience} as orb sprites from {@code from} into {@code player} and grants it when they land. False
   * where no client draws it; the caller then drops orbs as before.
   */
  static boolean flyExperience(PlayerRef player, Loc from, int experience) {
    FlyInPort port = FlyInPort.current();
    if (experience <= 0 || !port.available()
        || !port.flyExperience(experience, from, player, new FlyInSpec(Math.min(6, experience), XP_FLIGHT_TICKS, 0.6D, null))) {
      return false;
    }
    AdaptApi.scheduler().runEntity(player, () -> player.giveExp(experience), XP_FLIGHT_TICKS);
    return true;
  }

  private PickaxeSignals() {
  }

  /**
   * The registered, enabled adaptation {@code id} when the player holds it at an active level, learned, kept by a
   * mutation or lent by an upgrade that stands in for it; else null.
   */
  static @Nullable Adaptation<?> active(Id id, PlayerRef player) {
    return level(id, player) > 0 ? PairAbility.owned(id, Adaptation.class) : null;
  }

  /** The level the player works {@code id} at, its own or one an upgrade lends; 0 when missing or disabled. */
  static int level(Id id, PlayerRef player) {
    return Mutations.workingLevel(PairAbility.owned(id, Adaptation.class), player);
  }

  /** Whether any of the adaptations is active for the player. */
  static boolean anyActive(PlayerRef player, Id... ids) {
    for (Id id : ids) {
      if (active(id, player) != null) {
        return true;
      }
    }
    return false;
  }

  /** A deliberate air use keeps tool maintenance separate from mining and interacting with stations. */
  static boolean tendPick(PlayerInteractEvent event) {
    PlayerRef player = event.player();
    return event.hand() == Hand.MAIN_HAND && event.startsAirItemUse() && player.isSneaking()
        && ItemKinds.isPickaxe(player.inventory().mainHand());
  }

  /** A direct pick swing on ore, excluding placed blocks, area breaks and synthetic permission checks. */
  static boolean dugOre(BlockBreakEvent e) {
    return PickaxeVein.isOre(e.block().type()) && !veinBreak(e) && ownNaturalBreak(e);
  }

  /**
   * A break the player made themselves with a pickaxe in the main hand: not cancelled, not a protection probe, not a
   * bonus break and not a farmed block. Each true answer is remembered for {@link #minedWithin}.
   */
  static boolean ownNaturalBreak(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.protectionProbe() || BonusBreaks.isActive(player)
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || Mutations.farmed(e.block())) {
      return false;
    }
    LAST_MINED.put(player.uuid(), System.currentTimeMillis());
    return true;
  }

  /** Whether {@link #ownNaturalBreak} answered true for the player within the last {@code millis}. */
  static boolean minedWithin(PlayerRef player, long millis) {
    Long last = LAST_MINED.get(player.uuid());
    return last != null && System.currentTimeMillis() - last <= millis;
  }

  static void forget(UUID player) {
    LAST_MINED.remove(player);
  }

  static void clear() {
    LAST_MINED.clear();
  }

  private static Set<Id> naturalRock() {
    Set<Id> rock = new HashSet<>(PickaxeBore.STONE);
    rock.addAll(PickaxeDeepCore.DEEPSLATE_BLOCKS);
    for (String name : List.of("tuff", "calcite", "granite", "diorite", "andesite", "netherrack", "basalt",
        "smooth_basalt", "blackstone", "end_stone", "coal_ore", "copper_ore", "iron_ore", "gold_ore", "redstone_ore",
        "lapis_ore", "diamond_ore", "emerald_ore", "nether_gold_ore", "nether_quartz_ore", "gilded_blackstone")) {
      rock.add(Id.minecraft(name));
    }
    return Set.copyOf(rock);
  }

  /** A block a Veinminer or Motherlode chain broke, not the swung origin. */
  static boolean veinBreak(BlockBreakEvent e) {
    return VEIN_MINED.get(e.block()) && ItemKinds.isPickaxe(e.player().inventory().mainHand());
  }

  /** A stone face a Tunnel Bore or Earthshaker bore broke, not the swung origin. */
  static boolean boreBreak(BlockBreakEvent e) {
    PlayerRef player = e.player();
    return BonusBreaks.isActive(player) && boreStone(e.block().type())
        && ItemKinds.isPickaxe(player.inventory().mainHand())
        && anyActive(player, TUNNEL_BORE, EARTHSHAKER);
  }

  /**
   * Runs {@code action} once the current bonus break is over: abilities cannot fire inside a Tunnel Bore or
   * Earthshaker bore, so a bore-triggered ability fires on the next tick.
   */
  static void afterBore(PlayerRef player, Runnable action) {
    AdaptApi.scheduler().runEntity(player, action, 1);
  }

  /** Stone and deepslate a bore cuts. */
  static boolean boreStone(Id type) {
    return PickaxeBore.STONE.contains(type) || PickaxeDeepCore.DEEPSLATE_BLOCKS.contains(type);
  }

  /**
   * Unbreakable Pact or Eternal Pick held a pickaxe at its last durability point: the damage was cancelled and the
   * pickaxe sits at 1 durability. Read at MONITOR with cancelled events included.
   */
  static boolean pactHeld(PlayerItemDamageEvent e) {
    ItemRef item = e.item();
    if (!e.isCancelled() || e.damage() <= 0 || !ItemKinds.isPickaxe(item) || item.maxDamage() <= 1
        || item.damage() < item.maxDamage() - 1) {
      return false;
    }
    return anyActive(e.player(), UNBREAKABLE_PACT, ETERNAL_PICK);
  }

  /**
   * Stone Skin's current resistance tier, 0 to 4: the hidden Resistance effect it keeps on a miner who holds Stone
   * Skin or Eternal Pick.
   */
  static int stoneSkinStacks(PlayerRef player) {
    EffectInstance resistance = player.effect(RESISTANCE);
    if (resistance == null || resistance.isInfinite() || !PickaxeHardening.hardened(player, resistance)
        || !anyActive(player, STONE_SKIN, ETERNAL_PICK)) {
      return 0;
    }
    return Math.min(4, resistance.amplifier() + 1);
  }

  /** An Ore Chisel use its mutations act on: a pickaxe in the main hand of a holder of it. */
  static boolean chiselKey(PlayerRef player) {
    return ItemKinds.isPickaxe(player.inventory().mainHand()) && active(ORE_CHISEL, player) != null;
  }

  /** Quarry Sense took this click for a scan: a cancelled main-hand right click with a pickaxe by a holder of it. */
  static boolean quarryScan(PlayerInteractEvent e) {
    InteractAction action = e.action();
    return e.isCancelled() && (action == InteractAction.RIGHT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_BLOCK)
        && (e.hand() == null || e.hand() == Hand.MAIN_HAND)
        && ItemKinds.isPickaxe(e.player().inventory().mainHand())
        && active(QUARRY_SENSE, e.player()) != null;
  }

  /**
   * Scans around the player over the next ticks for blocks {@code matching} accepts and shows each one found to the
   * player alone for {@code ticks}; {@code found} then sees the matches on the player's thread.
   */
  static void reveal(Adaptation<?> owner, PlayerRef player, int radius, int maxResults, Predicate<Id> matching,
                     int ticks, Function<Id, Rgb> color, Consumer<List<BlockScan.Match>> found) {
    BlockScan.around(player.location())
        .radius(Math.max(1, radius))
        .denseRadius(Math.min(6, Math.max(1, radius)))
        .maxSamples(MAX_SCAN_SAMPLES)
        .maxResults(Math.max(1, maxResults))
        .matching(matching)
        .onComplete((BlockScan.Result result) -> AdaptApi.scheduler().runEntity(player, () -> {
          if (!player.isOnline() || !player.world().uid().equals(result.world().uid())) {
            return;
          }
          show(owner, player, result.world(), result.matches(), ticks, color);
          found.accept(result.matches());
        }))
        .build()
        .submit(owner, player.uuid());
  }

  /** {@link #reveal} with nothing more to do once the matches show. */
  static void reveal(Adaptation<?> owner, PlayerRef player, int radius, int maxResults, Predicate<Id> matching,
                     int ticks, Function<Id, Rgb> color) {
    reveal(owner, player, radius, maxResults, matching, ticks, color, (List<BlockScan.Match> found) -> {
    });
  }

  /** Shows each match still there to the player alone as a glowing block for {@code ticks}. */
  static void show(Adaptation<?> owner, PlayerRef player, WorldRef world, List<BlockScan.Match> matches, int ticks,
                   Function<Id, Rgb> color) {
    for (BlockScan.Match match : matches) {
      if (!match.supplied() && !world.blockAt(match.x(), match.y(), match.z()).type().equals(match.block())) {
        continue;
      }
      PickaxeQuarrySense.showOre(owner, player, new Loc(world, match.x(), match.y(), match.z()), match.block(),
          color.apply(match.block()), ticks);
    }
  }

  /**
   * Takes down the outline {@code owner} showed the breaker at the block they broke, so a mined ore leaves no glowing
   * ghost. Outlines show to one player, so only the breaker's is cleared.
   */
  static void clearShown(Adaptation<?> owner, BlockBreakEvent e) {
    BlockRef block = e.block();
    String key = "ore-" + block.x() + ":" + block.y() + ":" + block.z();
    UUID viewer = e.player().uuid();
    MarkPort.current().clearViewerKey(owner.getId().toString(), key, viewer);
    ViewerDisplayPort.current().clearViewerKey(owner.getId().toString(), key, viewer);
  }

  /** Durability Repair Rhythm and Eternal Pick have restored for the player so far, from their stat counters. */
  static double repaired(PlayerRef player) {
    PlayerProfile profile = AdaptApi.players().find(player).orElse(null);
    return profile == null ? 0D : profile.stat(REPAIR_RHYTHM_STAT) + profile.stat(ETERNAL_PICK_STAT);
  }
}
