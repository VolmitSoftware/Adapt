package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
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
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Enchanting leading Discovery, third ability: a treasure book clicked onto a compass charges it to point at the
 * nearest structure that holds that enchantment, a few times.
 */
public final class SeekingTome extends PairAbility<SeekingTome.Config> {
  private static final Id COMPASS = Id.minecraft("compass");
  private static final Map<Id, Id> HOMES = Map.of(
      Id.minecraft("mending"), Id.minecraft("stronghold"),
      Id.minecraft("frost_walker"), Id.minecraft("igloo"),
      Id.minecraft("soul_speed"), Id.minecraft("bastion_remnant"),
      Id.minecraft("swift_sneak"), Id.minecraft("ancient_city"));
  private static final DataKey<String> SEEKING = DataKey.adapt("enchanting-seeking-tome", DataCodecs.STRING);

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
        || e.currentItem().amount() != 1 || home(e.cursor()) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().mainHand();
    if ((e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || e.hand() != Hand.MAIN_HAND || !COMPASS.equals(held.type()) || !held.data().has(SEEKING) || getActiveLevel(player) <= 0) {
      return;
    }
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
    Id home = home(e.cursor());
    if (home == null) {
      return Outcome.MISSED;
    }
    ItemRef compass = e.currentItem().copy();
    compass.data().set(SEEKING, home + "|" + byLevel(getConfig().pulsesByLevel, use.level()));
    compass.setGlintOverride(true);
    e.setCancelled(true);
    e.setCurrentItem(compass);
    e.setCursor(AdaptApi.platform().host().items().empty());
    fx(use.player().eyeLocation(), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player())
        .particle(Particles.ENCHANT, 10, 0, 0, 0, 0.5D, 0.05D)
        .sound(Sounds.ITEM_LODESTONE_COMPASS_LOCK, 0.8F, 1.2F);
    return Outcome.INSTANT;
  }

  private Outcome pulse(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef compass = player.inventory().mainHand().copy();
    String raw = compass.data().get(SEEKING);
    String[] parts = raw == null ? new String[0] : raw.split("\\|", 2);
    if (parts.length != 2) {
      return Outcome.MISSED;
    }
    Loc found = player.world().locateNearestStructure(player.location(), Id.parse(parts[0]), getConfig().searchChunks, false);
    if (found == null) {
      return Outcome.MISSED;
    }
    int left = Integer.parseInt(parts[1]) - 1;
    if (left <= 0) {
      compass.data().remove(SEEKING);
      compass.setGlintOverride(null);
    } else {
      compass.data().set(SEEKING, parts[0] + "|" + left);
    }
    player.inventory().setMainHand(compass);
    player.setCompassTarget(found);
    int distance = (int) Math.round(found.position().withY(0D).distance(player.location().position().withY(0D)));
    HudStatus.show(player, TextFormat.LIGHT_PURPLE + Id.parse(parts[0]).path().replace('_', ' ') + TextFormat.GRAY + " " + distance + "m");
    fx(player.eyeLocation(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.END_ROD, 6, 0, 0, 0, 0.3D, 0.02D);
    return Outcome.INSTANT;
  }

  /** The structure a treasure book seeks: the home of the first treasure enchantment it holds. */
  private static @Nullable Id home(ItemRef book) {
    for (Id enchant : book.storedEnchantments().keySet()) {
      Id home = HOMES.get(enchant);
      if (home != null) {
        return home;
      }
    }
    return null;
  }

  @ConfigDescription("A treasure book clicked onto a compass charges it to point at the structure that holds it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pulses one book charges at levels 1, 2 and 3.", impact = "Higher values point the compass more times.")
    int[] pulsesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Chunks searched for the structure.", impact = "Higher values find farther structures but search longer.")
    int searchChunks = 64;
  }
}
