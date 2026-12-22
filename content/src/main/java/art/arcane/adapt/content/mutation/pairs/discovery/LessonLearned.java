package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Discovery leading Blocking, third ability: with a shield in hand, the save of Experimental Resistance cancels the
 * whole hit, the shield pays for it instead of your levels, and your next block within a moment is a Perfect Guard.
 */
public final class LessonLearned extends ResistPayingAbility<LessonLearned.Config> {
  static final Id CUE = Id.adapt("discovery/lesson_learned");
  private static final int CRACK_TICKS = 30;
  private static final Set<DamageCause> SHIELDABLE = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE, DamageCause.ENTITY_EXPLOSION, DamageCause.BLOCK_EXPLOSION, DamageCause.CONTACT,
      DamageCause.THORNS, DamageCause.FALLING_BLOCK, DamageCause.SONIC_BOOM, DamageCause.DRAGON_BREATH);

  private final Map<UUID, DamageCause> lastCause = playerState();
  private final Map<UUID, Long> guardUntil = playerState();

  public LessonLearned(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, durability(level), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player) {
      lastCause.put(player.uuid(), e.cause());
    }
  }

  /** The first hit a raised shield takes from the front inside the window after a save is parried as a Perfect Guard. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Long until = guardUntil.get(player.uuid());
    if (until == null) {
      return;
    }
    if (until < AdaptApi.clock().millis()) {
      guardUntil.remove(player.uuid());
      return;
    }
    if (BlockingParry.attacker(e.damager()) == null || !player.isBlocking() || !ReadTheStrike.shielded(player)
        || !BlockingShields.inFront(player, e.damager())) {
      return;
    }
    guardUntil.remove(player.uuid());
    e.setCancelled(true);
    ShieldAbility.Guard.takeOnShield(this, player, e.damage());
    MirrorGuard.notifyBlocked(player, e);
    BlockingPerfectGuard.parryFlash(this, player);
  }

  @Override
  protected boolean covers(PlayerRef player, int level, int levels) {
    return SHIELDABLE.contains(lastCause.get(player.uuid()))
        && shieldHand(player, durability(level)) != null;
  }

  @Override
  protected boolean cancelsHit(PlayerRef player, int level) {
    return true;
  }

  @Override
  protected boolean pay(PlayerRef player, int level, int levels) {
    int durability = durability(level);
    Hand hand = shieldHand(player, durability);
    if (hand == null) {
      return false;
    }
    PlayerInventoryRef inventory = player.inventory();
    ItemRef shield = inventory.hand(hand);
    shield.setDamage(shield.damage() + durability);
    boolean bare = ItemVariants.bareShield(shield);
    inventory.setHand(hand, shield);
    if (ItemVariants.live() && bare) {
      int worn = shield.maxDamage() <= 0 ? 0 : Math.min(100, shield.damage() * 100 / shield.maxDamage());
      int crack = Math.min(ItemVariants.SHIELD_CRACK.size() - 1, worn * ItemVariants.SHIELD_CRACK.size() / 100);
      ItemVariants.flashShield(player, ItemVariants.SHIELD_CRACK.get(crack), CRACK_TICKS);
    }
    guardUntil.put(player.uuid(), AdaptApi.clock().millis() + getConfig().guardWindowMillis);
    BlockingPerfectGuard.parryFlash(this, player);
    cue(player.location(), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.dust(SkillMaterial.ENCHANTING_EXPERIENCE, 0.8F), 10, 0D, FxAnchors.SHIELD_HEIGHT, 0D, 0.4D, 0D));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return true;
  }

  /** The hand holding a shield with more than {@code durability} uses left, main hand first; null when none does. */
  static @Nullable Hand shieldHand(PlayerRef player, int durability) {
    for (Hand hand : new Hand[]{Hand.MAIN_HAND, Hand.OFF_HAND}) {
      ItemRef item = player.inventory().hand(hand);
      if (item != null && BlockingShields.isShield(item) && !item.isUnbreakable()
          && item.maxDamage() - item.damage() > durability) {
        return hand;
      }
    }
    return null;
  }

  int durability(int level) {
    return Math.max(1, byLevel(getConfig().durabilityByLevel, level));
  }

  @ConfigDescription("With a shield in hand, Experimental Resistance cancels the whole hit and the shield pays instead of your levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shield durability one save costs at levels 1, 2 and 3.", impact = "Lower values wear the shield less per save.")
    int[] durabilityByLevel = {40, 30, 20};
    @ConfigDoc(value = "How long your next block counts as a Perfect Guard after a save, in milliseconds.", impact = "Higher values leave more time to raise the shield.")
    long guardWindowMillis = 3000L;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
