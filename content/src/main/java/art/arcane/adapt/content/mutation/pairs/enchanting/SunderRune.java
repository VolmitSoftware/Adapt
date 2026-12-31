package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Axes, first ability: an axe hit on a creature at Sundering Cleave's full shred detonates it for
 * damage by every enchantment level on the axe, half of it to the creatures the swing's cleave strikes, and the shred
 * starts over.
 */
public final class SunderRune extends PairAbility<SunderRune.Config> {
  private static final Id MAGIC = Id.minecraft("magic");
  private static final int TRACKED_TARGETS = 512;

  /** Attacker and target, each mapped to when that target may detonate again for that attacker. */
  private final Map<String, Long> readyAt = new ConcurrentHashMap<>();
  /** A melee detonation waiting for its swing's cleave, by attacker. */
  private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

  public SunderRune(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
    AxesKit.onCleave(this, this::cleaved);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().perLevelDamageByLevel, level), 1), 1);
    statLore(v, Format.pc(getConfig().splashShare, 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().targetCooldownMillisByLevel, level), 1), 3);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.fixed(e) || AbilityDamage.dealing()
        || getActiveLevel(player) <= 0 || !AxesKit.countsAsAxe(player, player.inventory().mainHand())
        || !full(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef axe = player.inventory().mainHand();
    double bonus = detonate(player, target, axe, use.level());
    if (bonus <= 0D) {
      return Outcome.MISSED;
    }
    pending.put(player.uuid(), new Pending(target.uuid(), AdaptApi.clock().tick(), bonus * getConfig().splashShare,
        mainEnchantment(axe)));
    return Outcome.QUIET;
  }

  /** Whether {@code target} carries the most shred stacks {@code player}'s Sundering Cleave can put on it. */
  static boolean full(PlayerRef player, LivingRef target) {
    SunderingCleave cleave = AxesKit.sunderingCleave(player);
    return cleave != null && cleave.stacks(player, target) >= cleave.getMaxStacks(cleave.getActiveLevel(player));
  }

  /**
   * Detonates {@code target}'s shred for a thrown or relayed hit: the enchantment levels of {@code axe} land on it,
   * half on every creature within Sundering Cleave's reach around it, and its shred clears. False when the player
   * lacks this ability or the target's cooldown still runs.
   */
  public boolean detonate(PlayerRef player, LivingRef target, ItemRef axe) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return false;
    }
    double bonus = detonate(player, target, axe, level);
    if (bonus <= 0D) {
      return false;
    }
    SunderingCleave cleave = AxesKit.sunderingCleave(player);
    double radius = cleave == null ? getConfig().thrownSplashRadius : cleave.getRadius();
    splash(player, target, AxesKit.around(player, target.location(), radius), bonus * getConfig().splashShare,
        mainEnchantment(axe));
    return true;
  }

  /** The bonus the detonation dealt before its caps, or 0 when nothing detonated. */
  private double detonate(PlayerRef player, LivingRef target, ItemRef axe, int level) {
    String key = player.uuid() + ":" + target.uuid();
    long now = AdaptApi.clock().millis();
    Long ready = readyAt.get(key);
    int levels = enchantLevels(axe);
    if ((ready != null && now < ready) || levels <= 0 || target.isDead() || !TargetRules.harmable(this, player, target)) {
      return 0D;
    }
    double bonus = levels * byLevel(getConfig().perLevelDamageByLevel, level);
    long cooldown = byLevel(getConfig().targetCooldownMillisByLevel, level);
    if (readyAt.size() >= TRACKED_TARGETS) {
      readyAt.values().removeIf((Long at) -> at <= now);
    }
    readyAt.put(key, now + cooldown);
    SunderingCleave cleave = AxesKit.sunderingCleave(player);
    if (cleave != null) {
      cleave.reset(target);
    }
    strike(player, target, bonus);
    HudStatus.cooldown(player, this, cooldown);
    detonationFx(player, target, mainEnchantment(axe), true);
    return bonus;
  }

  private void cleaved(PlayerRef player, SunderingCleave.Cleave cleave) {
    Pending waiting = pending.remove(player.uuid());
    if (waiting == null || waiting.tick() != AdaptApi.clock().tick() || !waiting.target().equals(cleave.primary().uuid())) {
      return;
    }
    splash(player, cleave.primary(), cleave.arcTargets(), waiting.splash(), waiting.rune());
  }

  private void splash(PlayerRef player, LivingRef center, List<LivingRef> around, double damage, Id rune) {
    for (LivingRef other : around) {
      if (other.uuid().equals(center.uuid()) || other.uuid().equals(player.uuid()) || other.isDead()
          || !TargetRules.harmable(this, player, other)) {
        continue;
      }
      strike(player, other, damage);
      detonationFx(player, other, rune, false);
    }
  }

  /** Magic damage on mobs up to the mob cap; armored damage on players up to the player cap, so armor still counts. */
  private void strike(PlayerRef player, LivingRef target, double bonus) {
    if (target instanceof PlayerRef) {
      double amount = Math.min(getConfig().playerCap, bonus);
      AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, amount, player));
    } else {
      double amount = Math.min(getConfig().mobCap, bonus);
      AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.dealAs(target, amount, MAGIC, player));
    }
  }

  /** Every enchantment level on the axe added up: Sharpness V, Efficiency V, Unbreaking III and Mending make 14. */
  static int enchantLevels(@Nullable ItemRef axe) {
    if (axe == null || axe.isEmpty()) {
      return 0;
    }
    int total = 0;
    for (int value : axe.enchantments().values()) {
      total += Math.max(0, value);
    }
    return total;
  }

  /** The axe's highest enchantment, which colours the runes; Sharpness when it has none. */
  static Id mainEnchantment(@Nullable ItemRef axe) {
    Id best = Id.minecraft("sharpness");
    int top = 0;
    if (axe == null || axe.isEmpty()) {
      return best;
    }
    for (Map.Entry<Id, Integer> enchant : axe.enchantments().entrySet()) {
      if (enchant.getValue() > top) {
        top = enchant.getValue();
        best = enchant.getKey();
      }
    }
    return best;
  }

  private void detonationFx(PlayerRef player, LivingRef target, Id enchantment, boolean primary) {
    Loc contact = FxAnchors.contact(target, player.location());
    Rgb rune = EnchantingPairKit.runeColor(enchantment);
    Vec3 away = contact.position().subtract(player.location().position()).withY(0D);
    Vec3 direction = away.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : away.normalize();
    EnchantingCues.play(this, contact, EnchantingDeclarations.CUE_SUNDER_RUNE,
        FxArgs.builder().color("rune", rune).vector("direction", direction).flag("primary", primary).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> {
          fx.particle(Particles.ENCHANT, primary ? 8 : 4, 0D, 0.2D, 0D, 0.3D, 0.4D)
              .particle(Particles.CRIT, primary ? 4 : 2, 0D, 0D, 0D, 0.2D, 0.2D);
          if (primary) {
            fx.chord(Sounds.ITEM_AXE_STRIP, 0.8F, 0.6F, Sounds.ENTITY_GENERIC_EXPLODE, 0.15F, 1.4F);
          }
        });
    EnchantingPairKit.packMark(this, contact, player, PackLook.RUNE_RING, rune, new Vec3(0.6D, 0.6D, 0.6D),
        Quat.IDENTITY, 8);
    if (primary) {
      EnchantingPairKit.packRise(this, contact, player, PackLook.SHARD, SkillMaterial.AXES_BARK, new Vec3(0.2D, 0.2D, 0.2D),
          -0.4D, 8);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    pending.remove(id);
    String prefix = id + ":";
    readyAt.keySet().removeIf((String key) -> key.startsWith(prefix));
  }

  @Override
  public void unregister() {
    readyAt.clear();
    pending.clear();
    super.unregister();
  }

  /** A melee detonation's splash, kept until the same swing's cleave reports its arc. */
  private record Pending(UUID target, long tick, double splash, Id rune) {
  }

  @ConfigDescription("An axe hit on a target at full shred detonates every enchantment level on the axe into it and the creatures around it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage per enchantment level on the axe at levels 1, 2 and 3.", impact = "Higher values make detonations hit harder.")
    double[] perLevelDamageByLevel = {1.0D, 1.5D, 2.0D};
    @ConfigDoc(value = "Share of the detonation each creature around the target takes.", impact = "Higher values hurt the pack more.")
    double splashShare = 0.5D;
    @ConfigDoc(value = "Most damage one detonation deals to a mob.", impact = "Higher values let heavily enchanted axes hit harder.")
    double mobCap = 30D;
    @ConfigDoc(value = "Most damage one detonation deals to a player; their armor reduces it further.", impact = "Higher values make detonations stronger in PvP.")
    double playerCap = 8D;
    @ConfigDoc(value = "Milliseconds before the same target can detonate again for you, at levels 1, 2 and 3.", impact = "Lower values detonate more often.")
    long[] targetCooldownMillisByLevel = {6000L, 5000L, 4000L};
    @ConfigDoc(value = "Blocks around a thrown detonation that take the splash when Sundering Cleave cannot give its reach.", impact = "Higher values splash farther.")
    double thrownSplashRadius = 4D;
  }
}
