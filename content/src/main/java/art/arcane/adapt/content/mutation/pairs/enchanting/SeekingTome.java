package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.CompassPort;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCurseCleansing;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.LocatedStructure;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Enchanting leading Discovery, third ability: any enchanted book clicked onto a compass charges it to point, a few
 * times, at the nearest loot structure that fits the book's enchantment family.
 */
public final class SeekingTome extends PairAbility<SeekingTome.Config> {
  private static final Id COMPASS = Id.minecraft("compass");
  private static final String LORE = "lore";
  /** Families in the order a book with several picks one. */
  private static final List<String> ORDER = List.of("frost", "fire", "tide", "edge", "ward", LORE);
  private static final Map<Id, String> FAMILIES = families();
  private static final Id RUINED_PORTAL = Id.minecraft("ruined_portal");
  private static final Map<String, List<Id>> CHAINS = Map.of(
      "frost", List.of(Id.minecraft("igloo"), RUINED_PORTAL),
      "fire", List.of(RUINED_PORTAL),
      "tide", List.of(Id.minecraft("shipwreck"), Id.minecraft("ocean_ruin"), RUINED_PORTAL),
      "edge", List.of(Id.minecraft("desert_pyramid"), Id.minecraft("jungle_temple"), RUINED_PORTAL),
      "ward", List.of(Id.minecraft("jungle_temple"), Id.minecraft("desert_pyramid"), RUINED_PORTAL),
      LORE, List.of(Id.minecraft("buried_treasure"), Id.minecraft("shipwreck"), RUINED_PORTAL));
  private static final DataKey<String> SEEKING = DataKey.adapt("enchanting-seeking-tome", DataCodecs.STRING);

  private final Cooldowns pulses = cooldowns();

  public SeekingTome(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().pulsesByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !EnchantingPairKit.isBookClick(e) || !COMPASS.equals(e.currentItem().type())
        || family(e.cursor()) == null) {
      return;
    }
    if (e.currentItem().amount() != 1) {
      e.setCancelled(true);
      refuse(player, Text.key(PairMessages.signatureKey(getSlot()) + ".one_compass"));
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().mainHand();
    if ((e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || e.hand() != Hand.MAIN_HAND || !COMPASS.equals(held.type()) || !held.data().has(SEEKING) || getActiveLevel(player) <= 0
        || !pulses.isReady(player.uuid(), getConfig().pulseCooldownMillis)) {
      return;
    }
    pulses.mark(player.uuid(), getConfig().pulseCooldownMillis);
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryClickEvent click = context(InventoryClickEvent.class);
    if (click != null) {
      return charge(use, click);
    }
    return context(PlayerInteractEvent.class) == null ? Outcome.MISSED : pulse(use);
  }

  private Outcome charge(BlockUse use, InventoryClickEvent e) {
    String family = family(e.cursor());
    if (family == null) {
      return Outcome.MISSED;
    }
    ItemRef compass = e.currentItem().copy();
    int charges = byLevel(getConfig().pulsesByLevel, use.level());
    compass.data().set(SEEKING, family + "|" + charges);
    compass.setGlintOverride(true);
    pips(compass, familyName(use.player(), family), charges, charges);
    e.setCancelled(true);
    e.setCurrentItem(compass);
    e.setCursor(AdaptApi.platform().host().items().empty());
    EnchantingCues.play(this, use.player().eyeLocation(), EnchantingDeclarations.CUE_SEEK_BIND, EnchantingCues.facing(use.player()), FxPriority.TRANSITION, use.player(),
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 10, 0, 0, 0, 0.5D, 0.05D)
            .sound(Sounds.ITEM_LODESTONE_COMPASS_LOCK, 0.8F, 1.2F));
    return Outcome.INSTANT;
  }

  private Outcome pulse(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef compass = player.inventory().mainHand().copy();
    String raw = compass.data().get(SEEKING);
    String[] parts = raw == null ? new String[0] : raw.split("\\|", 2);
    List<Id> chain = parts.length == 2 ? CHAINS.get(parts[0]) : null;
    if (chain == null) {
      return Outcome.MISSED;
    }
    LocatedStructure found = null;
    for (Id type : chain) {
      found = player.world().locateStructure(player.location(), type, getConfig().searchChunks, false);
      if (found != null) {
        break;
      }
    }
    String family = familyName(player, parts[0]);
    if (found == null) {
      refuse(player, Text.key(PairMessages.signatureKey(getSlot()) + ".not_found").with("family", family));
      return Outcome.MISSED;
    }
    int left = Integer.parseInt(parts[1]) - 1;
    if (left <= 0) {
      compass.data().remove(SEEKING);
      compass.setGlintOverride(null);
    } else {
      compass.data().set(SEEKING, parts[0] + "|" + left);
    }
    pips(compass, family, left, byLevel(getConfig().pulsesByLevel, use.level()));
    CompassPort compasses = CompassPort.current();
    if (compasses.available() && compasses.point(compass, found.at())) {
      player.inventory().setMainHand(compass);
      EnchantingCues.play(this, player.eyeLocation(), EnchantingDeclarations.CUE_SEEK_PULSE, EnchantingCues.facing(player), FxPriority.TRANSITION, player,
          (FxEmitter fx) -> fx
              .particle(Particles.END_ROD, 6, 0, 0, 0, 0.3D, 0.02D));
      return Outcome.INSTANT;
    }
    player.inventory().setMainHand(compass);
    player.setCompassTarget(found.at());
    int distance = (int) Math.round(found.at().position().withY(0D).distance(player.location().position().withY(0D)));
    HudStatus.show(player, TextFormat.LIGHT_PURPLE + found.structure().path().replace('_', ' ') + TextFormat.GRAY + " " + distance + "m");
    EnchantingCues.play(this, player.eyeLocation(), EnchantingDeclarations.CUE_SEEK_PULSE, EnchantingCues.facing(player), FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.END_ROD, 6, 0, 0, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  private void refuse(PlayerRef player, Text reason) {
    HudStatus.show(player, this, reason);
    FxPresets.failFizzle(this, player);
  }

  /** The charge left as pips in the compass tooltip, where components are registered. */
  private static void pips(ItemRef compass, String family, int left, int full) {
    if (!EnchantingCues.registered()) {
      return;
    }
    if (left <= 0) {
      EnchantingDeclarations.SEEKING.remove(compass);
      return;
    }
    EnchantingDeclarations.SEEKING.write(compass, family + " " + "#".repeat(left) + "-".repeat(Math.max(0, full - left)));
  }

  private String familyName(PlayerRef player, String family) {
    return Text.key(PairMessages.signatureKey(getSlot()) + ".family_" + family).resolve(player);
  }

  /** The family of the book's first non-curse enchantment in {@link #ORDER}; null for a book holding only curses. */
  private static @Nullable String family(ItemRef book) {
    String best = null;
    for (Id enchant : book.storedEnchantments().keySet()) {
      if (EnchantingCurseCleansing.isCurse(enchant)) {
        continue;
      }
      String family = FAMILIES.getOrDefault(enchant, LORE);
      if (best == null || ORDER.indexOf(family) < ORDER.indexOf(best)) {
        best = family;
      }
    }
    return best;
  }

  private static Map<Id, String> families() {
    Map<Id, String> families = new HashMap<>();
    put(families, "frost", "frost_walker");
    put(families, "fire", "fire_aspect", "flame", "fire_protection", "soul_speed");
    put(families, "tide", "respiration", "aqua_affinity", "depth_strider", "riptide", "loyalty", "channeling", "impaling",
        "luck_of_the_sea", "lure");
    put(families, "edge", "sharpness", "smite", "bane_of_arthropods", "sweeping_edge", "knockback", "looting", "power",
        "punch", "infinity", "piercing", "multishot", "quick_charge", "density", "breach", "wind_burst");
    put(families, "ward", "protection", "blast_protection", "projectile_protection", "feather_falling", "thorns",
        "swift_sneak");
    return Map.copyOf(families);
  }

  private static void put(Map<Id, String> families, String family, String... enchants) {
    for (String enchant : enchants) {
      families.put(Id.minecraft(enchant), family);
    }
  }

  @ConfigDescription("An enchanted book clicked onto a compass charges it to point at loot structures that fit the book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pulses one book charges at levels 1, 2 and 3.", impact = "Higher values point the compass more times.")
    int[] pulsesByLevel = {3, 6, 10};
    @ConfigDoc(value = "Chunks searched for each structure.", impact = "Higher values find farther structures but search longer.")
    int searchChunks = 64;
    @ConfigDoc(value = "Milliseconds between two pulses of one player.", impact = "Lower values allow faster repeat searches.")
    long pulseCooldownMillis = 2_000L;
  }
}
