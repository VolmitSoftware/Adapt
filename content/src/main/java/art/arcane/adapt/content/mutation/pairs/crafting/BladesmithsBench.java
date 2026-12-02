package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlotGroup;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Swords, first ability: a sword that rolls Masterwork also rolls extra attack damage, and two swords
 * merged at the table add their Heirloom Edge kills together.
 */
public final class BladesmithsBench extends PairAbility<BladesmithsBench.Config> {
  private static final Id EDGE = Id.adapt("bladesmith_edge");
  private static final DataKey<Double> ROLLED = DataKey.adapt("bladesmith_damage", DataCodecs.DOUBLE);
  private static final DataKey<Integer> HEIRLOOM_KILLS = DataKey.adapt("heirloom_edge_kills", DataCodecs.INT);
  private final BatchRoll rolls = new BatchRoll(this::temper);

  public BladesmithsBench(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().minimumByLevel, level), 1) + " - "
        + Format.f(byLevel(getConfig().maximumByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (!isSword(e.currentItem()) || getActiveLevel(player) <= 0) {
      return;
    }
    int kills = 0;
    int swords = 0;
    for (ItemRef cell : e.matrix()) {
      if (isSword(cell)) {
        swords++;
        Integer counted = cell.data().get(HEIRLOOM_KILLS);
        kills += counted == null ? 0 : counted;
      }
    }
    if (swords >= 2) {
      if (kills > 0 && Refunds.takes(e)) {
        fire(player, null, player.location(), false, new Merge(e, kills));
      }
      return;
    }
    rolls.craft(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareItemCraftEvent e) {
    rolls.prepare(e);
  }

  private ItemRef temper(PlayerRef player, ItemRef sword) {
    int level = getActiveLevel(player);
    if (level <= 0 || !Forging.isMasterwork(sword) || sword.data().get(ROLLED) != null) {
      return sword;
    }
    double low = byLevel(getConfig().minimumByLevel, level);
    double high = byLevel(getConfig().maximumByLevel, level);
    double damage = Math.round((low + ((high - low) * ThreadLocalRandom.current().nextDouble())) * 10D) / 10D;
    ItemRef tempered = sword.copy();
    tempered.setAttributeModifier(Attributes.ATTACK_DAMAGE, new AttributeMod(EDGE, damage, AttributeOperation.ADD_VALUE),
        EquipmentSlotGroup.MAINHAND);
    tempered.data().set(ROLLED, damage);
    List<String> lore = new ArrayList<>(tempered.lore());
    lore.add(TextFormat.AQUA + "+" + Format.f(damage, 1) + " " + Text.key(getLocalizationKey() + ".lore1").resolve());
    tempered.setLore(lore);
    return tempered;
  }

  @Override
  public Outcome run(BlockUse use) {
    Merge merge = context(Merge.class);
    if (merge == null) {
      return Outcome.MISSED;
    }
    ItemRef merged = merge.event().currentItem().copy();
    merged.data().set(HEIRLOOM_KILLS, merge.kills());
    merge.event().setCurrentItem(merged);
    cue(Refunds.bench(use.player()), new FxCue(CraftingPairCues.BLADESMITH, FxArgs.builder().integer("kills", merge.kills())
            .vector("direction", use.player().location().direction()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC,
        use.player(), (FxEmitter unused) -> {
        });
    return Outcome.INSTANT;
  }

  private static boolean isSword(ItemRef item) {
    return item != null && !item.isEmpty() && item.type().path().endsWith("_sword");
  }

  private record Merge(CraftItemEvent event, int kills) {
  }

  @ConfigDescription("Swords that roll Masterwork also roll extra attack damage, and merged swords add their Heirloom Edge kills together.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Least extra attack damage a Masterwork sword rolls at levels 1, 2 and 3.", impact = "Higher values make the worst roll better.")
    double[] minimumByLevel = {0.5D, 0.5D, 1D};
    @ConfigDoc(value = "Most extra attack damage a Masterwork sword rolls at levels 1, 2 and 3.", impact = "Higher values raise the best roll.")
    double[] maximumByLevel = {1D, 2D, 3D};
  }
}
