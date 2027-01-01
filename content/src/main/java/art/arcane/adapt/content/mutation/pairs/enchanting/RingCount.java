package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.DeathLoot;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Axes, third ability: natural logs Timberfall fells are banked as grain, and each axe swing that
 * hits a mob spends one grain to count the axe's enchantments a level higher, with no durability lost.
 */
public final class RingCount extends PairAbility<RingCount.Config> {
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id LOOTING = Id.minecraft("looting");
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id WOOD_HIT = Id.minecraft("block.wood.hit");
  private static final int FIRE_TICKS_PER_LEVEL = 80;
  private static final double KNOCKBACK_PER_LEVEL = 0.5D;
  private static final long LOOT_WINDOW_TICKS = 100L;

  private final MutationStore.PlayerSlot<Integer> grain = MutationStore.player(this, "grain", DataCodecs.INT, Integer.BYTES);
  /** The tick of each player's last grain swing, so the arc and the durability hit of that swing read it. */
  private final Map<UUID, Long> spentAt = new ConcurrentHashMap<>();
  private final Map<UUID, Id> lastWood = new ConcurrentHashMap<>();
  /** Victims of a grain swing with the Looting levels added for them, until the loot window closes. */
  private final Map<UUID, Integer> looted = new ConcurrentHashMap<>();
  private final DeathLoot loot = new DeathLoot();

  public RingCount(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stripped_oak_log"));
    AxeFelling.onFelled(getId(), this::felled);
    AxesKit.onCleave(this, this::cleaved);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bankByLevel, level), 1);
    statLore(v, "+" + byLevel(getConfig().deltaByLevel, level), 2);
  }

  /** Grain the player has banked. */
  public int grain(PlayerRef player) {
    Integer held = grain.get(player);
    return held == null ? 0 : Math.max(0, held);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    Id type = e.block().type();
    if (!e.isCancelled() && ItemKinds.isLog(type) && getActiveLevel(e.player()) > 0) {
      lastWood.put(e.player().uuid(), type);
    }
  }

  private void felled(PlayerRef player, Adaptation<?> by, BlockRef base, List<BlockRef> naturalLogs) {
    if (!isRuntimeRegistered() || !(by instanceof Timberfall)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    int logs = 0;
    for (BlockRef log : naturalLogs) {
      if (!Mutations.farmed(log) && !GrownLedger.isGrown(log)) {
        logs++;
      }
    }
    int held = grain(player);
    int banked = Math.min(byLevel(getConfig().bankByLevel, level), held + logs);
    if (logs > 0 && banked != held && grain.set(player, banked)) {
      showGrain(player, banked);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || target instanceof PlayerRef || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.fixed(e)
        || AbilityDamage.dealing() || getActiveLevel(player) <= 0 || grain(player) <= 0
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand()) || !TargetRules.harmable(this, player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    int held = grain(player);
    if (e == null || !(e.entity() instanceof LivingRef target) || held <= 0 || !grain.set(player, held - 1)) {
      return Outcome.MISSED;
    }
    spentAt.put(player.uuid(), AdaptApi.clock().tick());
    ItemRef axe = player.inventory().mainHand();
    int delta = byLevel(getConfig().deltaByLevel, use.level());
    Map<Id, Integer> raised = raised(axe, delta);
    double bonus = EnchantBoost.damageBonus(raised, target, null, false)
        - EnchantBoost.damageBonus(axe.enchantments(), target, null, false);
    if (bonus > 0D) {
      e.setDamage(e.damage() + bonus);
    }
    afterHit(player, target, axe, raised, true);
    showGrain(player, held - 1);
    swingFx(player, target);
    return Outcome.QUIET;
  }

  /**
   * The axe's Sharpness, Smite, Bane of Arthropods, Fire Aspect, Knockback and Looting raised by {@code delta}, each
   * held at its cap and never below the axe's own level; enchantments the axe lacks stay out.
   */
  Map<Id, Integer> raised(ItemRef axe, int delta) {
    Config config = getConfig();
    Map<Id, Integer> levels = new HashMap<>();
    put(levels, axe, EnchantBoost.SHARPNESS, delta, config.damageEnchantCap);
    put(levels, axe, EnchantBoost.SMITE, delta, config.damageEnchantCap);
    put(levels, axe, EnchantBoost.BANE_OF_ARTHROPODS, delta, config.damageEnchantCap);
    put(levels, axe, FIRE_ASPECT, delta, config.fireAspectCap);
    put(levels, axe, KNOCKBACK, delta, config.knockbackCap);
    put(levels, axe, LOOTING, delta, config.lootingCap);
    return levels;
  }

  private static void put(Map<Id, Integer> levels, ItemRef axe, Id enchantment, int delta, int cap) {
    int level = EnchantBoost.virtualLevel(axe, enchantment, delta, cap);
    if (level > 0) {
      levels.put(enchantment, level);
    }
  }

  /** The raised Fire Aspect, Knockback and Looting on one creature of the swing. */
  private void afterHit(PlayerRef player, LivingRef target, ItemRef axe, Map<Id, Integer> raised, boolean primary) {
    int fire = raised.getOrDefault(FIRE_ASPECT, 0);
    if (fire > 0) {
      target.setFireTicks(Math.max(target.fireTicks(), fire * FIRE_TICKS_PER_LEVEL));
    }
    int extraKnockback = raised.getOrDefault(KNOCKBACK, 0) - axe.enchantmentLevel(KNOCKBACK);
    if (primary && extraKnockback > 0) {
      Vec3 away = target.location().position().subtract(player.location().position()).withY(0D);
      if (away.lengthSquared() > 1.0E-6D) {
        target.setVelocity(target.velocity().add(away.normalize().multiply(KNOCKBACK_PER_LEVEL * extraKnockback)));
      }
    }
    int extraLooting = raised.getOrDefault(LOOTING, 0) - axe.enchantmentLevel(LOOTING);
    if (extraLooting > 0 && looted.size() < getConfig().maxTracked) {
      UUID struck = target.uuid();
      Integer mark = extraLooting;
      looted.put(struck, mark);
      Runnable fade = () -> {
        if (looted.remove(struck, mark)) {
          loot.forget(struck);
        }
      };
      if (!AdaptApi.scheduler().runEntity(target, fade, LOOT_WINDOW_TICKS, fade)) {
        fade.run();
      }
    }
  }

  private void cleaved(PlayerRef player, SunderingCleave.Cleave cleave) {
    if (!spentThisSwing(player)) {
      return;
    }
    ItemRef axe = player.inventory().mainHand();
    Map<Id, Integer> raised = raised(axe, byLevel(getConfig().deltaByLevel, Math.max(1, getActiveLevel(player))));
    for (LivingRef target : cleave.arcTargets()) {
      if (!(target instanceof PlayerRef) && TargetRules.harmable(this, player, target)) {
        afterHit(player, target, axe, raised, false);
      }
    }
  }

  private boolean spentThisSwing(PlayerRef player) {
    Long tick = spentAt.get(player.uuid());
    return tick != null && AdaptApi.clock().tick() - tick <= 1L;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemDamageEvent e) {
    if (!spentAt.isEmpty() && spentThisSwing(e.player()) && ItemKinds.isAxe(e.item())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!looted.isEmpty() && looted.containsKey(e.entity().uuid())) {
      loot.lethal(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Integer extra = looted.isEmpty() ? null : looted.remove(e.entity().uuid());
    PlayerRef killer = e.killer();
    if (extra == null || killer == null || Mutations.farmed(killer, e.entity())) {
      loot.forget(e.entity().uuid());
      return;
    }
    for (ItemRef drop : loot.copyable(e)) {
      if (drop.maxStackSize() > 1) {
        drop.setAmount(Math.min(drop.maxStackSize(), drop.amount() + ThreadLocalRandom.current().nextInt(extra + 1)));
      }
    }
  }

  private void showGrain(PlayerRef player, int count) {
    HudStatus.show(player, this, Text.key(PairMessages.signatureKey(getSlot()) + ".grain").with("grain", count));
  }

  private void swingFx(PlayerRef player, LivingRef target) {
    Loc contact = FxAnchors.contact(target, player.location());
    Id wood = lastWood.getOrDefault(player.uuid(), OAK_LOG);
    Vec3 look = player.location().direction().withY(0D);
    Vec3 direction = look.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : look.normalize();
    EnchantingCues.play(this, contact, EnchantingDeclarations.CUE_RING_COUNT,
        FxArgs.builder().id("block", wood).vector("direction", direction).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(wood)), 6, 0D, 0D, 0D, 0.35D, 0.05D)
            .sound(WOOD_HIT, 0.35F, 0.9F));
    EnchantingPairKit.packMark(this, contact, player, PackLook.SHARD, SkillMaterial.AXES_BARK, new Vec3(0.25D, 0.25D, 0.25D),
        Quat.IDENTITY, 6);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    spentAt.remove(e.player().uuid());
    lastWood.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    spentAt.clear();
    lastWood.clear();
    looted.clear();
    loot.clear();
    super.unregister();
  }

  @ConfigDescription("Natural logs Timberfall fells are banked as grain; each axe swing at a mob spends one to count the axe's enchantments higher.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most grain the bank holds at levels 1, 2 and 3.", impact = "Higher values store more raised swings.")
    int[] bankByLevel = {64, 128, 192};
    @ConfigDoc(value = "Enchantment levels a grain swing adds at levels 1, 2 and 3.", impact = "Higher values hit harder per swing.")
    int[] deltaByLevel = {1, 1, 2};
    @ConfigDoc(value = "Highest Sharpness, Smite or Bane of Arthropods level a grain swing reaches.", impact = "Higher values let heavily enchanted axes rise further.")
    int damageEnchantCap = 7;
    @ConfigDoc(value = "Highest Fire Aspect level a grain swing reaches.", impact = "Higher values burn longer.")
    int fireAspectCap = 4;
    @ConfigDoc(value = "Highest Knockback level a grain swing reaches.", impact = "Higher values push farther.")
    int knockbackCap = 4;
    @ConfigDoc(value = "Highest Looting level a grain swing reaches.", impact = "Higher values drop more loot.")
    int lootingCap = 5;
    @ConfigDoc(value = "Most creatures waiting for raised Looting at once.", impact = "Lower values save memory in huge fights.")
    int maxTracked = 256;
  }
}
