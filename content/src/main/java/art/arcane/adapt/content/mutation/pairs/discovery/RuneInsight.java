package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Enchanting, third ability: an Insight look on a creature or player also lists the enchantments on
 * its gear: armor at level 1, armor and held items at level 2, and everything with levels at level 3.
 */
public final class RuneInsight extends PairAbility<RuneInsight.Config> {
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
      EquipmentSlot.BODY};
  private static final EquipmentSlot[] HELD = {EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND};

  private static final String CHANNEL = "discovery-rune-insight";
  private static final Rgb GLYPH = new Rgb(190, 120, 255);
  private final GazeTimer gaze = new GazeTimer();
  private final Map<UUID, UUID> shown = playerState();

  public RuneInsight(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= 2 ? text("armor_and_held").resolve() : text("armor").resolve(), 1);
    statLore(v, level >= 3 ? text("with_levels").resolve() : text("names_only").resolve(), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> look(player));
      }
    }
  }

  private void look(PlayerRef player) {
    GazeTimer.Gaze look = getActiveLevel(player) <= 0 ? null : gaze.look(player, getConfig().gazeRange);
    if (look == null) {
      if (shown.remove(player.uuid()) != null) {
        HudStatus.clearAmbient(player, this);
      }
      return;
    }
    fire(player, look.target(), null, false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gaze.forget(e.player().uuid());
    shown.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    String runes = runes(target, use.level());
    if (runes.isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    MarkPort marks = MarkPort.current();
    if (!marks.renders(player) || !marks.entityText(CHANNEL, "gear", player, target, rows(target, use.level()),
        MarkStyle.outline(GLYPH), getConfig().rowTicks)) {
      HudStatus.ambient(player, this, runes);
    }
    UUID previous = shown.put(player.uuid(), target.uuid());
    return target.uuid().equals(previous) ? Outcome.MISSED : Outcome.INSTANT;
  }

  /** The enchantments on the creature's gear the level reads, joined into one line; empty when it has none. */
  static String runes(LivingRef target, int level) {
    List<String> parts = new ArrayList<>();
    read(target, ARMOR, level, parts);
    if (level >= 2) {
      read(target, HELD, level, parts);
    }
    return String.join(TextFormat.DARK_GRAY + ", ", parts);
  }

  /** One row per enchanted piece of gear the target wears or holds, its glyphs and levels side by side. */
  static List<String> rows(LivingRef target, int level) {
    List<String> rows = new ArrayList<>();
    List<EquipmentSlot[]> groups = level >= 2 ? List.of(ARMOR, HELD) : List.<EquipmentSlot[]>of(ARMOR);
    for (EquipmentSlot[] slots : groups) {
      for (EquipmentSlot slot : slots) {
        List<String> parts = new ArrayList<>();
        read(target, new EquipmentSlot[]{slot}, level, parts);
        if (!parts.isEmpty()) {
          rows.add(String.join(TextFormat.DARK_GRAY + " ", parts));
        }
      }
    }
    return rows;
  }

  private static void read(LivingRef target, EquipmentSlot[] slots, int level, List<String> parts) {
    for (EquipmentSlot slot : slots) {
      ItemRef item = target.equipment(slot);
      if (item == null || item.isEmpty()) {
        continue;
      }
      for (Map.Entry<Id, Integer> enchantment : item.enchantments().entrySet()) {
        String name = TextFormat.LIGHT_PURPLE + Format.capitalizeWords(enchantment.getKey().path().replace('_', ' '));
        parts.add(level >= 3 ? name + " " + TextFormat.WHITE + Format.toRoman(enchantment.getValue()) : name);
      }
    }
  }

  @Override
  public void unregister() {
    gaze.clear();
    super.unregister();
  }

  @ConfigDescription("An Insight look also lists the enchantments on the creature's gear.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a creature's gear can be read from, in blocks.", impact = "Higher values read gear from farther away.")
    double gazeRange = 24D;
    @ConfigDoc(value = "Ticks the gear rows stay over the creature, where clients draw marks.", impact = "Higher values keep the rows up longer.")
    int rowTicks = 60;
  }
}
