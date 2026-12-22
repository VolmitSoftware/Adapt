package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Axes, first ability: every arrow hit adds a Sundering Cleave shred stack to the target, in the same pool
 * and under the same cap as the axe's own, each stack adds to the arrow's damage, and an arrow into a raised shield
 * disables it once per lockout.
 */
public final class SplittingArrows extends PairAbility<SplittingArrows.Config> {
  private static final int LOCK_LIMIT = 256;
  private static final long TICK_MILLIS = 50L;
  private final Map<UUID, Map<UUID, Long>> shieldLocks = playerState();

  public SplittingArrows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
    statLore(v, Format.pc(getConfig().damagePerStack, 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().shieldDisableTicksByLevel, level) * TICK_MILLIS, 1), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || e.isCancelled() || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(use.target() instanceof LivingRef target) || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    if (target instanceof PlayerRef defender && defender.isBlocking()) {
      return disableShield(player, defender, use.level()) ? Outcome.QUIET : Outcome.MISSED;
    }
    int stacks = shred(player, target, use.level());
    if (stacks <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + (stacks * getConfig().damagePerStack)));
    Loc contact = FxAnchors.contact(target, player.location());
    cue(contact, new FxCue(RangedPairCues.SPLITTING_ARROWS, FxArgs.builder().integer("stacks", stacks).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter emitter) -> emitter
            .dustBurst(SkillMaterial.AXES_STEEL, 3 + stacks, 0.25D, 0.7F)
            .sound(Sounds.ITEM_ARMOR_EQUIP_IRON, 0.6F, 0.7F));
    return Outcome.QUIET;
  }

  /** Adds one Sundering Cleave shred stack at {@code level}; the stacks the target carries afterwards, 0 when none held. */
  int shred(PlayerRef player, LivingRef target, int level) {
    SunderingCleave sunder = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (sunder == null || !sunder.isEnabled()) {
      return 0;
    }
    sunder.shredAt(player, target, 1, byLevel(getConfig().fallbackArmorByLevel, level), byLevel(getConfig().stacksByLevel, level));
    return sunder.stacks(player, target);
  }

  private boolean disableShield(PlayerRef archer, PlayerRef defender, int level) {
    long now = AdaptApi.clock().tick();
    Map<UUID, Long> locks = shieldLocks.computeIfAbsent(archer.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    if (locks.size() > LOCK_LIMIT) {
      locks.values().removeIf((Long until) -> until <= now);
    }
    Long until = locks.get(defender.uuid());
    if (until != null && until > now) {
      return false;
    }
    locks.put(defender.uuid(), now + (getConfig().shieldLockMillis / TICK_MILLIS));
    defender.setCooldown(ArrowShots.SHIELD, byLevel(getConfig().shieldDisableTicksByLevel, level));
    cue(FxAnchors.contact(defender, archer.location()), new FxCue(RangedPairCues.SPLITTING_ARROWS, FxArgs.builder().flag("shield", true).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, archer, (FxEmitter emitter) -> emitter
            .particle(Particles.CRIT, 8, 0D, 0D, 0D, 0.3D, 0.2D)
            .sound(Sounds.ITEM_SHIELD_BREAK, 0.7F, 1F));
    return true;
  }

  @ConfigDescription("Arrow hits add Sundering Cleave shred stacks and damage, and an arrow into a raised shield disables it once per lockout.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Most shred stacks arrows build at levels 1, 2 and 3 when Sundering Cleave is not held. Held, its own cap applies.", impact = "Higher values let arrows strip more armor.")
    int[] stacksByLevel = {3, 4, 5};
    @ConfigDoc(value = "Armor each stack removes at levels 1, 2 and 3 when Sundering Cleave is not held.", impact = "Higher values make each arrow bite deeper.")
    double[] fallbackArmorByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Share of the arrow's damage each stack adds on that target.", impact = "Higher values make stacked targets fall faster.")
    double damagePerStack = 0.05D;
    @ConfigDoc(value = "Ticks an arrow disables a raised shield at levels 1, 2 and 3.", impact = "Higher values keep shields down longer.")
    int[] shieldDisableTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Milliseconds before the same target's shield can be disabled by you again.", impact = "Lower values let a stream of arrows pin a shield down.")
    long shieldLockMillis = 8_000L;
  }
}
