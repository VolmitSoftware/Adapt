package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Swords, third ability: fighting a single enemy, you read the enchantments on its gear, and your
 * sword ignores some of its Protection.
 */
public final class RuneReader extends PairAbility<RuneReader.Config> {
  private static final Rgb RUNE_VIOLET = new Rgb(176, 120, 255);
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final EquipmentSlot[] GEAR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET, EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND};
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

  private final Map<UUID, Long> shown = new ConcurrentHashMap<>();

  public RuneReader(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().ignoredByLevel, level), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef)
        || !ItemKinds.isSword(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || SwordDuels.countEngaged(player, getConfig().duelRadius) > 1) {
      return;
    }
    fire(player, null, e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Map<Id, Integer> read = new TreeMap<>();
    int protection = 0;
    for (EquipmentSlot slot : GEAR) {
      ItemRef worn = target.equipment(slot);
      if (worn == null || worn.isEmpty()) {
        continue;
      }
      worn.enchantments().forEach((Id enchant, Integer level) -> read.merge(enchant, level, Math::max));
    }
    for (EquipmentSlot slot : ARMOR) {
      ItemRef worn = target.equipment(slot);
      protection += worn == null ? 0 : worn.enchantmentLevel(PROTECTION);
    }
    int ignored = Math.min(protection, byLevel(getConfig().ignoredByLevel, use.level()));
    if (ignored > 0) {
      double kept = Math.max(0.2D, 1D - (getConfig().protectionPerLevel * ignored));
      e.setDamage(e.damage() / kept);
    }
    long now = System.currentTimeMillis();
    Long last = shown.get(player.uuid());
    MarkPort marks = MarkPort.current();
    boolean tagged = false;
    if (!read.isEmpty() && marks.renders(player)) {
      int ticks = (int) (getConfig().readoutMillis / 50L);
      marks.entity(EnchantingDeclarations.MARK_CHANNEL_RUNE_READER, target.uuid().toString(), player, target,
          MarkStyle.outline(RUNE_VIOLET).seenThroughWalls(), ticks);
      List<String> tags = new ArrayList<>(read.size());
      read.forEach((Id enchant, Integer level) -> tags.add(EnchantingBooks.name(enchant) + " " + level));
      tagged = marks.entityText(EnchantingDeclarations.MARK_CHANNEL_RUNE_READER, target.uuid() + "/tags", player, target,
          tags, MarkStyle.outline(RUNE_VIOLET), ticks);
    }
    if (!tagged && !read.isEmpty() && (last == null || now - last >= getConfig().readoutMillis)) {
      shown.put(player.uuid(), now);
      StringBuilder line = new StringBuilder();
      read.forEach((Id enchant, Integer level) -> {
        if (line.length() > 0) {
          line.append(TextFormat.GRAY).append(", ");
        }
        line.append(TextFormat.LIGHT_PURPLE).append(EnchantingBooks.name(enchant)).append(' ').append(level);
      });
      HudStatus.show(player, line.toString());
    }
    return ignored > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shown.remove(e.player().uuid());
  }

  @ConfigDescription("Fighting one enemy, you read its gear's enchantments and your sword ignores some of its Protection.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Protection levels your sword ignores at levels 1, 2 and 3.", impact = "Higher values hit armored foes harder.")
    int[] ignoredByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of damage one Protection level takes away, as vanilla counts it.", impact = "Higher values make ignored Protection worth more.")
    double protectionPerLevel = 0.04D;
    @ConfigDoc(value = "Blocks around you checked for other enemies before a fight counts as a duel.", impact = "Higher values ask for emptier fights.")
    double duelRadius = 12D;
    @ConfigDoc(value = "Milliseconds between gear readouts.", impact = "Lower values update the readout more often.")
    long readoutMillis = 2_000L;
  }
}
