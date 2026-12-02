package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.declare.AdaptIds;

/** Crafting leading Ranged, first ability: crafted arrows roll Masterwork and fly faster for it. */
public final class MasterworkFletching extends PairAbility<MasterworkFletching.Config> {
  static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"), Id.minecraft("tipped_arrow"));
  private final BatchRoll rolls = new BatchRoll(this::fletch);

  public MasterworkFletching(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().pierceByLevel, level)), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    if (ARROWS.contains(e.currentItem().type()) && getActiveLevel(e.player()) > 0) {
      rolls.craft(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareItemCraftEvent e) {
    rolls.prepare(e);
  }

  private ItemRef fletch(PlayerRef player, ItemRef arrows) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return arrows;
    }
    ItemRef rolled = Forging.roll(player, arrows, 1D, ThreadLocalRandom.current()::nextDouble);
    if (rolled == arrows) {
      return arrows;
    }
    List<String> lore = new ArrayList<>(rolled.lore());
    lore.add(TextFormat.GRAY + "+" + Format.pc(byLevel(getConfig().speedByLevel, level), 0) + " "
        + Text.key(getLocalizationKey() + ".lore1").resolve());
    int pierce = byLevel(getConfig().pierceByLevel, level);
    if (pierce > 0) {
      lore.add(TextFormat.GRAY + "+" + pierce + " " + Text.key(getLocalizationKey() + ".lore2").resolve());
    }
    rolled.setLore(lore);
    return rolled;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef)
        || !ShotFilter.launcher(getConfig().launchers, e.bow())
        || !Forging.isMasterwork(e.consumable()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent e = context(EntityShootBowEvent.class);
    if (e == null || !(e.projectile() instanceof ProjectileRef arrow)) {
      return Outcome.MISSED;
    }
    arrow.setVelocity(arrow.velocity().multiply(1D + byLevel(getConfig().speedByLevel, use.level())));
    FidelityKit.bolt(arrow, AdaptIds.EntityStyles.BOLT, Id.adapt("fletch"));
    int pierce = byLevel(getConfig().pierceByLevel, use.level());
    if (pierce > 0) {
      arrow.setPierceLevel(arrow.pierceLevel() + pierce);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Arrows you craft roll Masterwork, each stack of a batch on its own, and Masterwork arrows fly faster.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra speed of a Masterwork arrow at levels 1, 2 and 3.", impact = "Higher values make Masterwork arrows fly faster and hit harder.")
    double[] speedByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "Extra mobs a Masterwork arrow pierces at levels 1, 2 and 3.", impact = "Higher values let arrows pass through more mobs.")
    int[] pierceByLevel = {0, 0, 1};
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);
  }
}
