package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.sword.SwordsMachete;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Crafting, second ability: plants Machete cuts add up to crafting stock, sticks from bushes and
 * saplings and string from vines, and every cobweb gives string at once.
 */
public final class WeaversMachete extends PairAbility<WeaversMachete.Config> {
  private static final Id STICK = Id.minecraft("stick");
  private static final Id STRING = Id.minecraft("string");
  private static final Id COBWEB = Id.minecraft("cobweb");
  private static final Set<Id> BUSHES = Set.of(Id.minecraft("dead_bush"), Id.minecraft("bush"), Id.minecraft("rose_bush"));
  private static final Set<Id> VINES = Set.of(Id.minecraft("vine"), Id.minecraft("weeping_vines"),
      Id.minecraft("weeping_vines_plant"), Id.minecraft("twisting_vines"), Id.minecraft("twisting_vines_plant"),
      Id.minecraft("cave_vines"), Id.minecraft("cave_vines_plant"));

  private final Map<UUID, Stock> stock = new ConcurrentHashMap<>();

  public WeaversMachete(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"));
    requires(SwordsMachete.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().plantsPerItemByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) <= 0) {
      return;
    }
    SwordsKit.MacheteSwing swing = SwordsKit.macheteSwing(e);
    if (swing != null) {
      fire(swing.player(), null, swing.center(), false, swing);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stock.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    SwordsKit.MacheteSwing swing = context(SwordsKit.MacheteSwing.class);
    if (swing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<BlockRef> plants = Cuttings.sphere(swing.center(), swing.radius(), getConfig().maxPlantsPerSwing,
        (BlockRef block) -> material(block.type()) != null && !Mutations.farmed(block) && Cuttings.mayCut(this, player, block));
    if (plants.isEmpty()) {
      return Outcome.MISSED;
    }
    int per = Math.max(1, byLevel(getConfig().plantsPerItemByLevel, use.level()));
    Stock held = stock.computeIfAbsent(player.uuid(), (UUID id) -> new Stock());
    List<ItemRef> made = new ArrayList<>();
    for (BlockRef plant : plants) {
      Id type = plant.type();
      Id material = material(type);
      plant.breakNaturally(swing.sword());
      if (COBWEB.equals(type)) {
        made.add(Cuttings.item(STRING, 1));
      } else if (STICK.equals(material)) {
        held.sticks++;
        if (held.sticks >= per) {
          held.sticks -= per;
          made.add(Cuttings.item(STICK, 1));
        }
      } else {
        held.string++;
        if (held.string >= per) {
          held.string -= per;
          made.add(Cuttings.item(STRING, 1));
        }
      }
    }
    Cuttings.give(player, made, swing.center());
    if (!made.isEmpty()) {
      cue(player.location().add(0, 1, 0), new FxCue(SwordsPairCues.WEAVERS_MACHETE, FxArgs.builder().vector("from", swing.center().position()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
          .particle(Particles.WAX_ON, 3, 0, 0, 0, 0.2D, 0D));
    }
    return Outcome.INSTANT;
  }

  /** The crafting stock a plant counts toward: sticks for bushes and saplings, string for vines and cobwebs. */
  static @Nullable Id material(Id plant) {
    if (COBWEB.equals(plant) || VINES.contains(plant)) {
      return STRING;
    }
    if (BUSHES.contains(plant) || plant.path().endsWith("_sapling")) {
      return STICK;
    }
    return null;
  }

  private static final class Stock {
    private int sticks;
    private int string;
  }

  @ConfigDescription("Plants cut by Machete add up to sticks and string in your inventory; cobwebs always give string.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Plants cut for one stick or string at levels 1, 2 and 3.", impact = "Lower values give crafting stock faster.")
    int[] plantsPerItemByLevel = {10, 7, 4};
    @ConfigDoc(value = "Most plants one swing cuts.", impact = "Higher values cut more per swing.")
    int maxPlantsPerSwing = 16;

    public Config() {
      cooldownMillisByLevel = new long[]{1_500L, 1_250L, 1_000L};
    }
  }
}
