package art.arcane.adapt.content.mutation.pairs.hunter;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.crafting.CraftingBulkArtisan;
import art.arcane.adapt.content.adaptation.hunter.HunterDropToInventory;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.ListIterator;

/**
 * Hunter leading Crafting, first ability: kill drops Items Drop to Inventory catches are dressed on the spot: bones to
 * bone meal, string to wool by fours, rotten flesh to leather, up to a Bulk Artisan sized batch per kill.
 */
public final class FieldDressing extends PairAbility<FieldDressing.Config> {
  public FieldDressing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("loom"));
    requires(HunterDropToInventory.ID, CraftingBulkArtisan.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || victim instanceof PlayerRef || GolemKillCredit.isGolemKill(victim) || e.drops().isEmpty()
        || getActiveLevel(killer) <= 0 || HunterKit.level(killer, HunterDropToInventory.ID) <= 0
        || HunterKit.level(killer, CraftingBulkArtisan.ID) <= 0) {
      return;
    }
    fire(killer, victim, null, Mutations.farmed(killer, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int budget = byLevel(getConfig().itemsByLevel, use.level());
    List<ItemRef> dressed = new ArrayList<>();
    ListIterator<ItemRef> drops = e.drops().listIterator();
    while (drops.hasNext() && budget > 0) {
      ItemRef drop = drops.next();
      Recipe recipe = drop == null || drop.isEmpty() ? null : recipe(drop.type());
      if (recipe == null) {
        continue;
      }
      int used = (Math.min(drop.amount(), budget) / recipe.input()) * recipe.input();
      if (used <= 0) {
        continue;
      }
      budget -= used;
      ItemRef product = AdaptApi.platform().host().items().create(recipe.output(), (used / recipe.input()) * recipe.yield());
      dressed.add(product);
      dress(use.player(), e.entity(), drop.copyWithAmount(1), product);
      if (used >= drop.amount()) {
        drops.remove();
      } else {
        drops.set(drop.copyWithAmount(drop.amount() - used));
      }
    }
    if (dressed.isEmpty()) {
      return Outcome.MISSED;
    }
    e.drops().addAll(dressed);
    return Outcome.INSTANT;
  }

  /**
   * Flies the raw drop halfway toward the hunter, where it turns into its product with a puff; the product finishes the
   * trip with the rest of the kill's drops.
   */
  private void dress(PlayerRef hunter, LivingRef victim, ItemRef raw, ItemRef product) {
    FlyInPort port = FlyInPort.current();
    if (!port.available()) {
      return;
    }
    Loc from = victim.location().add(0D, victim.height() * 0.5D, 0D);
    Loc eye = hunter.eyeLocation();
    Loc middle = from.add((eye.x() - from.x()) * 0.5D, ((eye.y() - from.y()) * 0.5D) + 0.6D, (eye.z() - from.z()) * 0.5D);
    int travel = getConfig().halfwayTicks;
    if (!port.fly(raw, from, middle, new FlyInSpec(1, travel, 0.4D, null))) {
      return;
    }
    AdaptApi.scheduler().runAt(middle, () -> cue(middle, new FxCue(HunterPairCues.FIELD_DRESSING,
            FxArgs.builder().id("product", product.type()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, hunter,
        (FxEmitter emitter) -> emitter.burst(Particles.POOF, 3, 0.1D)), travel);
  }

  private static Recipe recipe(Id type) {
    return switch (type.isMinecraft() ? type.path() : "") {
      case "bone" -> new Recipe(1, Id.minecraft("bone_meal"), 3);
      case "string" -> new Recipe(4, Id.minecraft("white_wool"), 1);
      case "rotten_flesh" -> new Recipe(1, Id.minecraft("leather"), 1);
      default -> null;
    };
  }

  private record Recipe(int input, Id output, int yield) {
  }

  @ConfigDescription("Kill drops are dressed on the spot: bones to bone meal, string to wool, rotten flesh to leather.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Drop items converted per kill at levels 1, 2 and 3.", impact = "Higher values dress more of each kill.")
    int[] itemsByLevel = {4, 8, 16};
    @ConfigDoc(value = "Ticks the raw drop flies before it turns into its product where clients draw fly-ins.", impact = "Higher values show the change later.")
    int halfwayTicks = 6;
  }
}
