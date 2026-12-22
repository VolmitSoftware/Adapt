package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Chronos, third ability: in a fight, every non-curse enchantment level on the held melee weapon cuts
 * its swing recharge, up to a cap by level and at most 15% while players are in the fight. The cut is a transient
 * attack speed modifier on the player, never written to the item, removed on item change or when the fight ends.
 */
public final class QuickenedEdge extends PairAbility<QuickenedEdge.Config> {
  static final String SLOT = "quickened_edge";
  private static final Id HAT = Id.minecraft("block.note_block.hat");
  private static final String CURSE_SUFFIX = "_curse";
  private static final double TICKS_PER_SECOND = 20D;
  private static final double MARK_SIZE = 0.2D;

  private final Set<UUID> quickened = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> glintAt = new ConcurrentHashMap<>();

  public QuickenedEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config config = getConfig();
    statLore(v, Format.pc(byLevel(config.cutPerLevelByLevel, level), 1), 1);
    statLore(v, Format.pc(byLevel(config.capByLevel, level), 0), 2);
    statLore(v, Format.pc(config.pvpCap, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    setInterval(getConfig().refreshMillis);
  }

  /** Swords, axes, maces, spears and tridents. */
  static boolean meleeWeapon(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && (ItemKinds.isSword(item) || ItemKinds.isAxe(item) || ItemKinds.isMace(item)
        || ItemKinds.isSpear(item) || ItemKinds.isTrident(item));
  }

  /** Every enchantment level on {@code item} except curses. */
  static int enchantLevels(ItemRef item) {
    int total = 0;
    for (Map.Entry<Id, Integer> entry : item.enchantments().entrySet()) {
      if (!entry.getKey().path().endsWith(CURSE_SUFFIX)) {
        total += Math.max(0, entry.getValue());
      }
    }
    return total;
  }

  /** The recharge cut for {@code weapon} at {@code level}, with the PvP cap when players are in the fight. */
  double cut(ItemRef weapon, int level, boolean pvp) {
    Config config = getConfig();
    double cap = byLevel(config.capByLevel, level);
    if (pvp) {
      cap = Math.min(cap, config.pvpCap);
    }
    return Math.max(0D, Math.min(cap, byLevel(config.cutPerLevelByLevel, level) * enchantLevels(weapon)));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.finalDamage() > 0D)) {
      return;
    }
    PlayerRef attacker = attacker(e.damager());
    boolean pvp = attacker != null && e.entity() instanceof PlayerRef;
    if (attacker != null && getActiveLevel(attacker) > 0) {
      fire(attacker, null, attacker.location(), false, new Fight(pvp));
      if (e.damager() instanceof PlayerRef && quickened.contains(attacker.uuid())) {
        scheduleGlint(attacker);
      }
    }
    if (e.entity() instanceof PlayerRef victim && getActiveLevel(victim) > 0) {
      fire(victim, null, victim.location(), false, new Fight(attacker != null));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Fight fight = context(Fight.class);
    if (fight == null) {
      return Outcome.MISSED;
    }
    refresh(use.player(), true, fight.pvp());
    return quickened.contains(use.player().uuid()) ? Outcome.QUIET : Outcome.MISSED;
  }

  private static @Nullable PlayerRef attacker(@Nullable EntityRef damager) {
    if (damager instanceof PlayerRef player) {
      return player;
    }
    if (damager instanceof ProjectileRef projectile && projectile.shooter() instanceof PlayerRef shooter) {
      return shooter;
    }
    return null;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0) {
      remove(player);
      AdaptApi.scheduler().runEntity(player, () -> refresh(player, false, false), 1L);
    }
  }

  @Override
  public boolean hasTickDemand() {
    return !quickened.isEmpty();
  }

  @Override
  public void onTick() {
    for (UUID id : quickened) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player == null || !player.isOnline()) {
        quickened.remove(id);
        continue;
      }
      AdaptApi.scheduler().runEntity(player, () -> refresh(player, false, false));
    }
  }

  /**
   * Applies, retunes or removes the modifier: {@code hit} marks a hit this moment that the combat log may not hold
   * yet, and {@code pvpHit} a player on the other side of it.
   */
  void refresh(PlayerRef player, boolean hit, boolean pvpHit) {
    Config config = getConfig();
    int level = getActiveLevel(player);
    ItemRef weapon = player.inventory().mainHand();
    boolean fighting = hit || CombatTag.since(player, CombatTag.Side.EITHER, false) <= config.combatMillis;
    if (level <= 0 || !fighting || !meleeWeapon(weapon)) {
      remove(player);
      return;
    }
    boolean pvp = pvpHit || CombatTag.inPvp(player, config.combatMillis);
    double cut = cut(weapon, level, pvp);
    if (cut <= 0D) {
      remove(player);
      return;
    }
    AdaptAttributeService.get().apply(player, getId().toString(), SLOT, Attributes.ATTACK_SPEED, 1D / (1D - cut) - 1D,
        AttributeOperation.ADD_MULTIPLIED_TOTAL);
    quickened.add(player.uuid());
  }

  private void remove(PlayerRef player) {
    if (quickened.remove(player.uuid())) {
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.ATTACK_SPEED);
    }
  }

  /** The clock-dial glint at the next full recharge, at most once per glint gap. */
  private void scheduleGlint(PlayerRef player) {
    long now = AdaptApi.clock().millis();
    Long last = glintAt.get(player.uuid());
    if (last != null && now - last < getConfig().glintGapMillis) {
      return;
    }
    double speed = AdaptAttributeService.get().value(player, Attributes.ATTACK_SPEED);
    if (speed <= 0D) {
      return;
    }
    glintAt.put(player.uuid(), now);
    long ticks = Math.max(1L, (long) Math.ceil(TICKS_PER_SECOND / speed));
    AdaptApi.scheduler().runEntity(player, () -> glint(player), ticks);
  }

  private void glint(PlayerRef player) {
    if (!quickened.contains(player.uuid())) {
      return;
    }
    EnchantingCues.play(this, player, EnchantingDeclarations.CUE_QUICKENED_EDGE, FxArgs.EMPTY, FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.4F), 2,
            FxAnchors.handOffset(player, Hand.MAIN_HAND).x(), FxAnchors.HAND_HEIGHT,
            FxAnchors.handOffset(player, Hand.MAIN_HAND).z(), 0.05D, 0D).sound(HAT, 0.25F, 1.6F));
    EnchantingPairKit.packMark(this, FxAnchors.hand(player, Hand.MAIN_HAND), player, PackLook.TIME_HAND,
        SkillMaterial.CHRONOS_BRASS, new Vec3(MARK_SIZE, MARK_SIZE, MARK_SIZE), Quat.IDENTITY, getConfig().glintTicks);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    remove(e.player());
    glintAt.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    for (UUID id : quickened) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player != null) {
        AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.ATTACK_SPEED);
      }
    }
    quickened.clear();
    glintAt.clear();
    super.unregister();
  }

  /** A hit dealt or taken this moment; {@code pvp} when a player is on the other side. */
  private record Fight(boolean pvp) {
  }

  @ConfigDescription("In a fight, every enchantment level on your melee weapon makes its swing recharge faster, less against players.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Recharge cut per non-curse enchantment level at levels 1, 2 and 3, as a share.", impact = "Higher values swing faster with fewer enchantments.")
    double[] cutPerLevelByLevel = {0.02D, 0.025D, 0.03D};
    @ConfigDoc(value = "Largest recharge cut at levels 1, 2 and 3, as a share.", impact = "Higher values allow faster swings.")
    double[] capByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Largest recharge cut while a player is in the fight, as a share.", impact = "Higher values swing faster in PvP.")
    double pvpCap = 0.15D;
    @ConfigDoc(value = "How long after the last hit dealt or taken the fight lasts, in milliseconds.", impact = "Higher values keep the faster recharge between hits longer.")
    long combatMillis = 5000L;
    @ConfigDoc(value = "How often the cut is checked while it runs, in milliseconds.", impact = "Lower values drop it closer to the end of a fight at more cost.")
    long refreshMillis = 500L;
    @ConfigDoc(value = "Shortest time between two recharge glints, in milliseconds.", impact = "Higher values show the glint less often.")
    long glintGapMillis = 1000L;
    @ConfigDoc(value = "How long the pack tier's dial mark shows, in ticks.", impact = "Higher values keep it up longer.")
    int glintTicks = 6;
  }
}
