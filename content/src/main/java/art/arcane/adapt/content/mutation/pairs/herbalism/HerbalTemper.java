package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlotGroup;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Herbalism leading Crafting, second ability: a Grand Artisan reforge with eight of a temper crop in the off hand offers
 * one roll tempered with the crop's attribute bonus. Level 1 makes the temper three times the Masterwork Edge chance,
 * level 2 guarantees it, level 3 guarantees it at the top of its range. Weapons and tools take weapon families,
 * armor takes armor families, and each piece carries one temper, replaced by the next.
 */
public final class HerbalTemper extends PairAbility<HerbalTemper.Config> {
  private static final Id TEMPER_KEY = Id.adapt("herbal_temper");
  private static final DataKey<String> TEMPER = DataKey.adapt("herbal_temper", DataCodecs.STRING);
  private static final String WEAPON = "weapon";

  private final ThreadLocal<Temper> rolled = new ThreadLocal<>();
  private final List<Subscription> hooks;

  public HerbalTemper(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("smithing_table"));
    requires(GrandArtisan.ID);
    hooks = List.of(GrandArtisan.reforgeBias(new Bias()), GrandArtisan.registerRoll(new Roll()));
  }

  @Handle
  public void on(AdaptStoppingEvent e) {
    hooks.forEach(Subscription::cancel);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int weight = byLevel(getConfig().weightByLevel, level);
    String control = weight > 0 ? "x" + weight
        : Text.key(getLocalizationKey() + (level >= getConfig().topRollFromLevel ? ".top_roll" : ".guaranteed")).resolve();
    statLore(v, control, 1);
  }

  /** The family the off-hand crop picks for {@code gear}, or null when it does not temper it. */
  private @Nullable Family family(PlayerRef player, ItemRef gear, @Nullable ItemRef extra) {
    if (extra == null || extra.isEmpty() || !extra.type().isMinecraft() || extra.amount() < getConfig().cropCost
        || getActiveLevel(player) <= 0 || HerbalismParts.level(GrandArtisan.ID, player) <= 0) {
      return null;
    }
    Family family = getConfig().familyByCrop.get(extra.type().path());
    if (family == null || Id.tryParse(family.attribute) == null) {
      return null;
    }
    boolean weapon = CraftingMasterwork.isTool(gear.type());
    return weapon == WEAPON.equals(family.gear) ? family : null;
  }

  /** The temper this reforge offers, or null when the level 1 weighting missed; stable for one piece and crop. */
  @Nullable Temper roll(PlayerRef player, ItemRef gear, ItemRef extra) {
    Family family = family(player, gear, extra);
    if (family == null) {
      return null;
    }
    int level = getActiveLevel(player);
    SplittableRandom random = new SplittableRandom(CraftingMasterwork.reforgeSeed(gear) * 31L + extra.type().hashCode());
    int weight = byLevel(getConfig().weightByLevel, level);
    if (weight > 0 && random.nextDouble() >= Math.min(1D, weight * getConfig().baseFamilyChance)) {
      return null;
    }
    double top = Math.max(family.min, family.max);
    double value = level >= getConfig().topRollFromLevel ? top : family.min + (top - family.min) * random.nextDouble();
    return new Temper(extra.type().path(), family, Math.min(top, value));
  }

  /** {@code gear} with its old temper taken off and {@code temper} put on, in its own lore line. */
  ItemRef temper(ItemRef gear, Temper temper) {
    ItemRef tempered = gear.copy();
    List<String> lore = new ArrayList<>(tempered.lore());
    String old = tempered.data().get(TEMPER);
    if (old != null) {
      Family previous = getConfig().familyByCrop.get(old);
      if (previous != null && Id.tryParse(previous.attribute) != null) {
        tempered.removeAttributeModifier(Id.parse(previous.attribute), TEMPER_KEY);
        lore.remove(line(old));
      }
    }
    Family family = temper.family();
    AttributeOperation operation = "multiply".equals(family.operation) ? AttributeOperation.ADD_MULTIPLIED_BASE
        : AttributeOperation.ADD_VALUE;
    EquipmentSlotGroup slot = WEAPON.equals(family.gear) ? EquipmentSlotGroup.MAINHAND : EquipmentSlotGroup.ARMOR;
    tempered.setAttributeModifier(Id.parse(family.attribute), new AttributeMod(TEMPER_KEY, temper.value(), operation), slot);
    tempered.data().set(TEMPER, temper.crop());
    lore.add(line(temper.crop()));
    tempered.setLore(lore);
    return tempered;
  }

  private String line(String crop) {
    return TextFormat.GREEN + Text.key(getLocalizationKey() + ".tempered").withMarkup("crop", readable(crop)).resolve();
  }

  private static String readable(String path) {
    return path.replace('_', ' ').toLowerCase(Locale.ROOT);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Taken taken = context(Taken.class);
    PlayerRef player = use.player();
    if (taken == null) {
      return Outcome.MISSED;
    }
    int cost = getConfig().cropCost;
    ItemRef held = player.inventory().offHand();
    if (held != null && taken.crop().equals(held.type()) && held.amount() >= cost) {
      player.inventory().setOffHand(held.amount() > cost ? held.copyWithAmount(held.amount() - cost)
          : AdaptApi.platform().host().items().empty());
    } else {
      player.inventory().removeItem(taken.crop(), cost);
    }
    ItemRef crop = AdaptApi.platform().host().items().create(taken.crop(), 1);
    HerbalismFidelity.cue(this, FxAnchors.hand(player, Hand.MAIN_HAND), "herbal_temper",
        FxArgs.builder().id("crop", taken.crop()).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.itemCrack(crop), 8, 0D, 0D, 0D, 0.15D, 0.05D)
            .sound(Id.minecraft("block.smithing_table.use"), 0.8F, 1.1F));
    return Outcome.QUIET;
  }

  /** Spends the crops when a reforge this crop leaned is taken. */
  private final class Bias implements GrandArtisan.ReforgeBias {
    @Override
    public @Nullable CraftingMasterwork.Bias bias(PlayerRef player, ItemRef gear, ItemRef extra) {
      return family(player, gear, extra) == null ? null : CraftingMasterwork.Bias.NONE;
    }

    @Override
    public void reforged(PlayerRef player, ItemRef extra) {
      if (extra != null && !extra.isEmpty()) {
        fire(player, null, player.location(), false, new Taken(extra.type()));
      }
    }
  }

  /** Offers the tempered piece in place of the last normal roll. */
  private final class Roll implements GrandArtisan.RollKind {
    @Override
    public boolean offered(PlayerRef reforger, ItemRef gear) {
      Temper temper = roll(reforger, gear, reforger.inventory().offHand());
      if (temper == null) {
        rolled.remove();
        return false;
      }
      rolled.set(temper);
      return true;
    }

    @Override
    public ItemRef apply(ItemRef gear) {
      Temper temper = rolled.get();
      rolled.remove();
      return temper == null ? gear : temper(gear, temper);
    }
  }

  private record Taken(Id crop) {
  }

  record Temper(String crop, Family family, double value) {
  }

  /** One crop's attribute bonus. */
  public static class Family {
    @ConfigDoc(value = "Attribute the temper raises, as a namespaced id.", impact = "Change it to make this crop raise another attribute.")
    String attribute = "minecraft:attack_damage";
    @ConfigDoc(value = "weapon for swords, axes and tools; armor for armor pieces.", impact = "Decides which gear this crop tempers.")
    String gear = WEAPON;
    @ConfigDoc(value = "add adds the value; multiply adds it as a share of the base value.", impact = "Pick multiply for speed-like attributes.")
    String operation = "add";
    @ConfigDoc(value = "Lowest value a temper rolls.", impact = "Higher values make every temper stronger.")
    double min = 0.5D;
    @ConfigDoc(value = "Highest value a temper rolls, and the value at the top roll level.", impact = "Higher values raise the cap.")
    double max = 1D;

    Family() {
    }

    Family(String attribute, String gear, String operation, double min, double max) {
      this.attribute = attribute;
      this.gear = gear;
      this.operation = operation;
      this.min = min;
      this.max = max;
    }
  }

  private static Map<String, Family> defaultFamilies() {
    Map<String, Family> families = new LinkedHashMap<>();
    families.put("nether_wart", new Family("minecraft:attack_damage", WEAPON, "add", 0.5D, 1D));
    families.put("cocoa_beans", new Family("minecraft:attack_speed", WEAPON, "add", 0.1D, 0.25D));
    families.put("glow_berries", new Family("minecraft:luck", WEAPON, "add", 0.5D, 1D));
    families.put("sweet_berries", new Family("minecraft:movement_speed", "armor", "multiply", 0.02D, 0.04D));
    families.put("melon_slice", new Family("minecraft:max_health", "armor", "add", 1D, 2D));
    families.put("pumpkin", new Family("minecraft:armor_toughness", "armor", "add", 0.5D, 1D));
    families.put("kelp", new Family("minecraft:knockback_resistance", "armor", "add", 0.03D, 0.05D));
    return families;
  }

  @ConfigDescription("A Grand Artisan reforge with eight of a crop in the off hand offers a roll tempered with the crop's attribute bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "The bonus each temper crop gives, keyed by the crop's item name.", impact = "Edit an entry to change what that crop tempers.")
    Map<String, Family> familyByCrop = defaultFamilies();
    @ConfigDoc(value = "How many times the base chance the temper lands at levels 1, 2 and 3; 0 means it always lands.", impact = "Higher values make the temper likelier before it is guaranteed.")
    int[] weightByLevel = {3, 0, 0};
    @ConfigDoc(value = "Base chance a temper lands, which the level weight multiplies; the Masterwork Edge's own chance.", impact = "Higher values make level 1 tempers likelier.")
    double baseFamilyChance = 0.15D;
    @ConfigDoc(value = "Level from which the temper always rolls the top of its range.", impact = "Lower values give top rolls sooner.")
    int topRollFromLevel = 3;
    @ConfigDoc(value = "Crops a tempered reforge takes from the off hand, on top of its normal cost.", impact = "Higher values make each temper cost more crops.")
    int cropCost = 8;
  }
}
