package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Architect leading Pickaxe, third ability: Mason's Eraser with a pickaxe in hand gives your placed sand back as glass,
 * cobblestone as stone and clay as terracotta, as Autosmelt smelts ore.
 */
public final class KilnEraser extends PairAbility<KilnEraser.Config> {
  private static final Map<String, String> KILN = Map.of(
      "sand", "glass", "red_sand", "glass", "cobblestone", "stone", "clay", "terracotta",
      "cobbled_deepslate", "deepslate", "stone", "smooth_stone", "stone_bricks", "cracked_stone_bricks",
      "netherrack", "nether_brick", "wet_sponge", "sponge");
  private final PlacedBlocks placed = new PlacedBlocks(512);
  private final MinuteBudget budget = new MinuteBudget();

  public KilnEraser(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("furnace"));
    requires(ArchitectDemolition.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerMinuteByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    placed.forget(e.block());
    if (fired(e.block().type()) != null && getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (placed.isEmpty() || !ItemKinds.isPickaxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !placed.placedBy(e.block(), player.uuid(), getConfig().windowMillis)) {
      return;
    }
    ArchitectDemolition eraser = owned(ArchitectDemolition.ID, ArchitectDemolition.class);
    if (eraser != null && Parents.level(eraser, player) > 0) {
      fire(player, null, e.block().center(), false, new Firing(e.block().type()));
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
    budget.forget(e.player().uuid());
  }

  /** The raw block an erase gives back, to be swapped for its fired form once the eraser has handed it over. */
  record Firing(Id raw) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Firing firing = context(Firing.class);
    PlayerRef player = use.player();
    Id result = firing == null ? null : fired(firing.raw());
    if (result == null || budget.left(player.uuid(), byLevel(getConfig().blocksPerMinuteByLevel, use.level())) <= 0) {
      return Outcome.MISSED;
    }
    budget.spend(player.uuid(), 1);
    Id raw = firing.raw();
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.inventory().removeItem(raw, 1) == 1) {
        Erasing.give(player, AdaptApi.platform().host().items().create(result, 1),
            player.world().blockAt(player.location()));
      }
    }, 1);
    cue(use.center(), FxCue.of(ArchitectDeclarations.Cues.KILN_GLOW), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.FLAME, 6, 0.3D)
            .sound(Sounds.BLOCK_FURNACE_FIRE_CRACKLE, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  static @Nullable Id fired(Id raw) {
    String result = KILN.get(raw.path());
    return result == null || !raw.isMinecraft() ? null : Id.minecraft(result);
  }

  @ConfigDescription("Mason's Eraser with a pickaxe gives your placed sand, cobblestone and clay back fired.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks fired a minute at levels 1, 2 and 3.", impact = "Higher values smelt more of your build.")
    int[] blocksPerMinuteByLevel = {32, 64, 128};
    @ConfigDoc(value = "How long a placement counts for the kiln, in milliseconds; keep it near Mason's Eraser's window.", impact = "Higher values fire older placements.")
    long windowMillis = 60_000L;
  }
}
