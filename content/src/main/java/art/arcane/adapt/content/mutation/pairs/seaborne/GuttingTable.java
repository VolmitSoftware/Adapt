package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Crafting, first ability: fish come up with extra portions and junk comes up broken into materials. */
public final class GuttingTable extends PairAbility<GuttingTable.Config> {
  private static final Id CUT = Id.minecraft("ui.stonecutter.take_result");
  /** An extra portion's flight from the catch to the hand. */
  private static final FlyInSpec EXTRA = new FlyInSpec(1, 10, 0.6D, null);
  private static final Set<Id> FISH = Set.of(Id.minecraft("cod"), Id.minecraft("salmon"), Id.minecraft("tropical_fish"),
      Id.minecraft("pufferfish"));
  private static final Map<Id, List<Part>> JUNK = Map.of(
      Id.minecraft("leather_boots"), List.of(new Part("leather", 2)),
      Id.minecraft("bowl"), List.of(new Part("oak_planks", 1)),
      Id.minecraft("fishing_rod"), List.of(new Part("stick", 2), new Part("string", 1)),
      Id.minecraft("bow"), List.of(new Part("stick", 2), new Part("string", 2)),
      Id.minecraft("tripwire_hook"), List.of(new Part("stick", 1), new Part("oak_planks", 1)),
      Id.minecraft("glass_bottle"), List.of(new Part("glass", 1)));

  public GuttingTable(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cod"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().portionChanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    ItemEntityRef caught = SeaborneKit.caught(e);
    PlayerRef player = e.player();
    if (caught == null || getActiveLevel(player) <= 0
        || (!FISH.contains(caught.item().type()) && !JUNK.containsKey(caught.item().type()))
        || !caught.item().enchantments().isEmpty()) {
      return;
    }
    fire(player, null, caught.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerFishEvent e = context(PlayerFishEvent.class);
    ItemEntityRef caught = e == null ? null : SeaborneKit.caught(e);
    if (caught == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef item = caught.item();
    List<Part> parts = JUNK.get(item.type());
    if (parts != null) {
      caught.setItem(SeaborneKit.item(Id.minecraft(parts.get(0).path()), parts.get(0).amount()));
      for (Part part : parts.subList(1, parts.size())) {
        SeaborneKit.flyInto(this, player, SeaborneKit.item(Id.minecraft(part.path()), part.amount()), caught.location(), EXTRA);
      }
    } else if (ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().portionChanceByLevel, use.level())) {
      SeaborneKit.flyInto(this, player, item.copyWithAmount(1), caught.location(), EXTRA);
    } else {
      return Outcome.MISSED;
    }
    Fx.cue(this, caught, new FxCue(SeaborneDeclarations.Cues.GUTTING_CUT, FxArgs.EMPTY), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 3, 0D, 0.2D, 0D, 0.15D, 0.05D)
            .particle(Particles.SPLASH, 6, 0D, 0.2D, 0D, 0.3D, 0.05D)
            .sound(CUT, 0.5F, 1.2F));
    return Outcome.INSTANT;
  }

  private record Part(String path, int amount) {
  }

  @ConfigDescription("Fish you catch can come with an extra portion, and boots, bowls and rods come up broken into their materials.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a caught fish brings an extra portion at levels 1, 2 and 3.", impact = "Higher values give more fish.")
    double[] portionChanceByLevel = {0.5D, 0.75D, 1D};
  }
}
