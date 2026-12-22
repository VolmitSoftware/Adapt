package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.OfferPicks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Discovery, first ability: looting a chest inside an ancient city, bastion, igloo or stronghold
 * attunes the player's enchanting tables to that structure's treasure enchantment, one offer per stored charge.
 */
public final class RuinTable extends PairAbility<RuinTable.Config> {
  private static final Id TREASURE_ICON = Id.minecraft("filled_map");
  private static final Map<Id, Id> TREASURES = Map.of(
      Id.minecraft("ancient_city"), Id.minecraft("swift_sneak"),
      Id.minecraft("bastion_remnant"), Id.minecraft("soul_speed"),
      Id.minecraft("igloo"), Id.minecraft("frost_walker"),
      Id.minecraft("stronghold"), Id.minecraft("mending"));
  /** How long a fresh attune waits for its chest to close before it shows nothing. */
  static final long ATTUNE_WAIT_MILLIS = 30_000L;
  private static final double CHEST_TOP = 0.875D;
  private static final int ATTUNE_PACK_TICKS = 30;
  private static final DataKey<String> ATTUNED = DataKey.adapt("enchanting-ruin-table", DataCodecs.STRING);

  private final OfferPicks picks = new OfferPicks();
  private final Map<UUID, Pending> attunes = new ConcurrentHashMap<>();

  public RuinTable(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cracked_stone_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().chargesByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerLootGenerateEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    Id treasure = null;
    for (GeneratedStructure structure : FirstVisits.structuresAround(e.location())) {
      treasure = TREASURES.get(structure.structure());
      if (treasure != null) {
        break;
      }
    }
    if (treasure == null) {
      return;
    }
    Attunement held = attunement(player);
    int charges = held != null && held.treasure().equals(treasure)
        ? Math.min(byLevel(getConfig().chargesByLevel, level), held.charges() + 1) : 1;
    player.data().set(ATTUNED, treasure + "|" + charges);
    HudStatus.show(player, TextFormat.LIGHT_PURPLE + name(treasure) + TextFormat.GRAY + " x" + charges);
    attunes.put(player.uuid(), new Pending(e.location(), System.currentTimeMillis()));
  }

  /** The rune sets into the lid once the chest's menu closes, so the menu does not hide it. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    Pending pending = attunes.remove(e.player().uuid());
    if (pending == null || System.currentTimeMillis() - pending.at() > ATTUNE_WAIT_MILLIS) {
      return;
    }
    Loc lid = lid(pending.container());
    EnchantingPairKit.packMark(this, lid.add(0D, 0.01D, 0D), e.player(), PackLook.GLYPH, SkillMaterial.ENCHANTING_INK,
        new Vec3(0.4D, 0.4D, 0.4D), Quat.axisAngle(1F, 0F, 0F, (float) (-Math.PI / 2D)), ATTUNE_PACK_TICKS);
    EnchantingCues.play(this, lid, EnchantingDeclarations.CUE_RUIN_ATTUNE, FxArgs.EMPTY, FxPriority.AMBIENT, e.player(),
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 8, 0, 0.1D, 0, 0.3D, 0.05D)
            .particle(Particles.WAX_ON, 1, 0, 0.05D, 0, 0D, 0D));
  }

  /** The top face of the container at {@code centre}: a chest's lid sits two sixteenths under a full block. */
  static Loc lid(Loc centre) {
    BlockRef block = centre.world() == null ? null : centre.world().blockAt(centre);
    Id type = block == null ? null : block.type();
    double top = type != null && type.path().endsWith("chest") && !type.path().equals("ender_chest") ? CHEST_TOP : 1D;
    return centre.withPosition(new Vec3(Math.floor(centre.x()) + 0.5D, Math.floor(centre.y()) + top,
        Math.floor(centre.z()) + 0.5D));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef player = e.player();
    picks.clear(player);
    dropQuote(player);
    if (getActiveLevel(player) <= 0 || attunement(player) == null) {
      return;
    }
    quote(player, null, e.table().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PrepareItemEnchantEvent e = context(PrepareItemEnchantEvent.class);
    Attunement attunement = e == null ? null : attunement(use.player());
    if (attunement == null) {
      return Outcome.MISSED;
    }
    List<EnchantOffer> offers = e.offers();
    // Seeded like the vanilla offers, so taking the item out and back in cannot reroll the treasure.
    Random roll = new Random(((long) use.player().enchantmentSeed() << 32)
        ^ (31L * e.item().type().hashCode() + attunement.treasure().hashCode()));
    boolean offered = false;
    for (int button = 0; button < offers.size(); button++) {
      EnchantOffer offer = offers.get(button);
      if (roll.nextDouble() < byLevel(getConfig().chanceByLevel, use.level()) && offer != null) {
        picks.pick(use.player(), button, offer, attunement.treasure(), 1);
        offered = true;
      }
    }
    if (offered) {
      picks.commit(e, TREASURE_ICON);
      EnchantingCues.play(this, use.center(), EnchantingDeclarations.CUE_RUIN_OFFER, FxArgs.EMPTY, FxPriority.AMBIENT, use.player(),
          (FxEmitter fx) -> fx
              .particle(Particles.ENCHANT, 10, 0, 0.4D, 0, 0.5D, 0.05D));
    }
    return offered ? Outcome.INSTANT : Outcome.MISSED;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    Attunement attunement = attunement(player);
    picks.apply(e);
    // Where offers are real the table grants the pick itself and apply() adds nothing, so read what the take carries;
    // tables never roll these treasure enchantments on their own.
    if (attunement == null || !e.enchantsToAdd().containsKey(attunement.treasure())) {
      return;
    }
    if (attunement.charges() <= 1) {
      player.data().remove(ATTUNED);
    } else {
      player.data().set(ATTUNED, attunement.treasure() + "|" + (attunement.charges() - 1));
    }
    spendQuote(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    picks.forget(e.player().uuid());
    attunes.remove(e.player().uuid());
  }

  /** The treasure the player's tables are attuned to and the charges left; null, clearing it, when unreadable. */
  private static @Nullable Attunement attunement(PlayerRef player) {
    String raw = player.data().get(ATTUNED);
    if (raw == null) {
      return null;
    }
    String[] parts = raw.split("\\|", 2);
    try {
      Id treasure = parts.length == 2 ? Id.parse(parts[0]) : null;
      int charges = parts.length == 2 ? Integer.parseInt(parts[1]) : 0;
      if (treasure != null && charges > 0 && TREASURES.containsValue(treasure)) {
        return new Attunement(treasure, charges);
      }
    } catch (RuntimeException ignored) {
      // Falls through to clear the value.
    }
    player.data().remove(ATTUNED);
    return null;
  }

  private static String name(Id treasure) {
    return treasure.path().replace('_', ' ');
  }

  private record Attunement(Id treasure, int charges) {
  }

  private record Pending(Loc container, long at) {
  }

  @ConfigDescription("Looting a chest in a structure attunes your enchanting tables to that structure's treasure enchantment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance each offer turns into the treasure enchantment at levels 1, 2 and 3.", impact = "Higher values offer treasure more often.")
    double[] chanceByLevel = {0.45D, 0.75D, 1D};
    @ConfigDoc(value = "Treasure enchants stored from looted chests at levels 1, 2 and 3.", impact = "Higher values let more chests stack up before you enchant.")
    int[] chargesByLevel = {1, 2, 3};
  }
}
