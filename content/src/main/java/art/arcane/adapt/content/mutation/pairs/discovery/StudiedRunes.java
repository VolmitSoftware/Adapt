package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingAscension;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Enchanting, third ability: against a species you have studied your weapon's best damage
 * enchantment counts as the one that suits the creature, a few levels down at first, and an Insight look also lists the
 * enchantments on the creature's gear.
 */
public final class StudiedRunes extends PairAbility<StudiedRunes.Config> {
  static final Id CUE = Id.adapt("discovery/studied_runes");
  static final Id SHARPNESS = Id.minecraft("sharpness");
  static final Id SMITE = Id.minecraft("smite");
  static final Id BANE = Id.minecraft("bane_of_arthropods");
  static final Id IMPALING = Id.minecraft("impaling");
  private static final List<Id> DAMAGE = List.of(SHARPNESS, SMITE, BANE, IMPALING);
  private static final Id UNDEAD_TAG = Id.minecraft("undead");
  private static final Id ARTHROPOD_TAG = Id.minecraft("arthropod");
  private static final Id AQUATIC_TAG = Id.minecraft("sensitive_to_impaling");
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
      EquipmentSlot.BODY};
  private static final EquipmentSlot[] HELD = {EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND};
  private static final String CHANNEL = "discovery-studied-runes";
  private static final Rgb GLYPH = new Rgb(190, 120, 255);

  private final GazeTimer gaze = new GazeTimer();
  private final Map<UUID, UUID> shown = playerState();

  public StudiedRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(-offset(level), 0), 1);
    unlockLore(v, text("lore2"));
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

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef || AbilityDamage.fixed(e)) {
      return;
    }
    PlayerRef attacker = SpeciesNotes.attacker(e.damager());
    if (attacker == null || getActiveLevel(attacker) <= 0 || weapon(e.damager(), attacker) == null
        || !SpeciesBank.has(attacker, victim.type())) {
      return;
    }
    fire(attacker, victim, null, Mutations.farmed(attacker, victim), e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gaze.forget(e.player().uuid());
    shown.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef victim = use.target();
    PlayerRef player = use.player();
    ItemRef weapon = e == null ? null : weapon(e.damager(), player);
    if (e == null || victim == null || weapon == null) {
      return Outcome.MISSED;
    }
    double extra = extraDamage(weapon, victim, use.level());
    if (extra <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + extra);
    Vec3 from = player.location().position().subtract(victim.location().position());
    FxArgs args = FxArgs.builder().vector("from", from).number("height", victim.height() * getConfig().glyphHeight).build();
    cue(victim.location(), new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.ENCHANT, getConfig().glyphParticles, 0.4D));
    return Outcome.INSTANT;
  }

  /** The weapon a hit swings: the held item for a melee hit, the trident's own item for a thrown one; null otherwise. */
  private static ItemRef weapon(EntityRef damager, PlayerRef attacker) {
    if (damager instanceof ProjectileRef projectile) {
      return TRIDENT.equals(projectile.type()) ? projectile.item() : null;
    }
    return damager.uuid().equals(attacker.uuid()) ? attacker.inventory().mainHand() : null;
  }

  /**
   * What the weapon's best damage enchantment, counted at the studied level and as whichever of the four suits the
   * victim, adds beyond what the weapon already applies to it; never negative.
   */
  double extraDamage(ItemRef weapon, LivingRef victim, int level) {
    if (weapon == null || weapon.isEmpty()) {
      return 0D;
    }
    int highest = 0;
    double own = 0D;
    List<Id> suits = suiting(victim);
    for (Id enchantment : DAMAGE) {
      int owned = EnchantingAscension.effectiveLevel(weapon, enchantment);
      highest = Math.max(highest, owned);
      if (suits.contains(enchantment)) {
        own += bonus(enchantment, owned);
      }
    }
    int counted = highest + offset(level);
    double best = 0D;
    for (Id enchantment : suits) {
      best = Math.max(best, bonus(enchantment, counted));
    }
    return highest <= 0 ? 0D : Math.max(0D, best - own);
  }

  /** Sharpness always, plus each of Smite, Bane of Arthropods and Impaling whose kind the victim belongs to. */
  private List<Id> suiting(LivingRef victim) {
    RegistryLookup registries = AdaptApi.platform().host().registries();
    List<Id> suits = new ArrayList<>();
    suits.add(SHARPNESS);
    if (registries.isTagged(RegistryKind.ENTITY_TYPE, UNDEAD_TAG, victim.type()) || victim.has(EntityTrait.UNDEAD)) {
      suits.add(SMITE);
    }
    if (registries.isTagged(RegistryKind.ENTITY_TYPE, ARTHROPOD_TAG, victim.type()) || victim.has(EntityTrait.SPIDER)) {
      suits.add(BANE);
    }
    if (registries.isTagged(RegistryKind.ENTITY_TYPE, AQUATIC_TAG, victim.type()) || victim.has(EntityTrait.WATER_MOB)
        || victim.has(EntityTrait.FISH)) {
      suits.add(IMPALING);
    }
    return suits;
  }

  /** The vanilla damage the enchantment adds at the level against a creature it suits. */
  double bonus(Id enchantment, int level) {
    if (level <= 0) {
      return 0D;
    }
    return SHARPNESS.equals(enchantment) ? getConfig().sharpnessFirst + getConfig().sharpnessPerLevel * (level - 1)
        : getConfig().typedPerLevel * level;
  }

  int offset(int level) {
    return Math.min(0, byLevel(getConfig().levelOffsetByLevel, level));
  }

  private void look(PlayerRef player) {
    GazeTimer.Gaze look = getActiveLevel(player) <= 0 ? null : gaze.look(player, getConfig().gazeRange);
    if (look == null) {
      if (shown.remove(player.uuid()) != null) {
        HudStatus.clearAmbient(player, this);
      }
      return;
    }
    LivingRef target = look.target();
    String runes = runes(target);
    if (runes.isEmpty()) {
      return;
    }
    MarkPort marks = MarkPort.current();
    if (!marks.renders(player) || !marks.entityText(CHANNEL, "gear", player, target, rows(target), MarkStyle.outline(GLYPH),
        getConfig().rowTicks)) {
      HudStatus.ambient(player, this, runes);
    }
    shown.put(player.uuid(), target.uuid());
  }

  /** The enchantments on the creature's armor and held items joined into one line; empty when it has none. */
  static String runes(LivingRef target) {
    List<String> parts = new ArrayList<>();
    for (EquipmentSlot[] group : List.of(ARMOR, HELD)) {
      read(target, group, parts);
    }
    return String.join(TextFormat.DARK_GRAY + ", ", parts);
  }

  /** One row per enchanted piece of gear the target wears or holds. */
  static List<String> rows(LivingRef target) {
    List<String> rows = new ArrayList<>();
    for (EquipmentSlot[] group : List.of(ARMOR, HELD)) {
      for (EquipmentSlot slot : group) {
        List<String> parts = new ArrayList<>();
        read(target, new EquipmentSlot[]{slot}, parts);
        if (!parts.isEmpty()) {
          rows.add(String.join(TextFormat.DARK_GRAY + " ", parts));
        }
      }
    }
    return rows;
  }

  private static void read(LivingRef target, EquipmentSlot[] slots, List<String> parts) {
    for (EquipmentSlot slot : slots) {
      ItemRef item = target.equipment(slot);
      if (item == null || item.isEmpty()) {
        continue;
      }
      for (Map.Entry<Id, Integer> enchantment : new LinkedHashMap<>(item.enchantments()).entrySet()) {
        parts.add(TextFormat.LIGHT_PURPLE + Format.capitalizeWords(enchantment.getKey().path().replace('_', ' ')) + " "
            + TextFormat.WHITE + Format.toRoman(enchantment.getValue()));
      }
    }
  }

  @Override
  public void unregister() {
    gaze.clear();
    super.unregister();
  }

  @ConfigDescription("Against studied species your weapon's damage enchantment counts as the one that suits them, and Insight lists the enchantments on their gear.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Levels added to your highest damage enchantment at levels 1, 2 and 3; zero or below.", impact = "Values closer to zero make the counted level stronger.")
    int[] levelOffsetByLevel = {-2, -1, 0};
    @ConfigDoc(value = "Sharpness damage at level 1, the vanilla value.", impact = "Changes how much a Sharpness level adds.")
    double sharpnessFirst = 1D;
    @ConfigDoc(value = "Sharpness damage for each level after the first, the vanilla value.", impact = "Changes how much a Sharpness level adds.")
    double sharpnessPerLevel = 0.5D;
    @ConfigDoc(value = "Damage per level of Smite, Bane of Arthropods and Impaling, the vanilla value.", impact = "Changes how much a suited level adds.")
    double typedPerLevel = 2.5D;
    @ConfigDoc(value = "Where the glyph sits on the creature, as a share of its height.", impact = "Higher values lift the glyph.")
    double glyphHeight = 0.6D;
    @ConfigDoc(value = "Enchant particles in the plain fallback when the client draws no glyph.", impact = "Higher values show a bigger burst.")
    int glyphParticles = 8;
    @ConfigDoc(value = "Farthest a creature's gear can be read from, in blocks.", impact = "Higher values read gear from farther away.")
    double gazeRange = 24D;
    @ConfigDoc(value = "Ticks the gear rows stay over the creature, where clients draw marks.", impact = "Higher values keep the rows up longer.")
    int rowTicks = 60;
  }
}
