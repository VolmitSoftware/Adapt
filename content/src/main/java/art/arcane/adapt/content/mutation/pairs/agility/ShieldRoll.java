package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Blocking, second ability: a roll with a shield in your off hand comes up straight into Bastion
 * Stance, keeping its knockback resistance and projectile cut for a few seconds.
 */
public final class ShieldRoll extends PairAbility<ShieldRoll.Config> {
  private static final Id CUE_DEFLECT = Id.adapt("agility/shield_deflect");
  private static final Id CUE_WARD = Id.adapt("agility/shield_roll");
  private static final Id LAYER_WARD = LayerLook.declare(Id.adapt("agility/shield_ward"), LayerLook.item(LayerLook.Anchor.OFF_HAND));
  private static final String SLOT = "shield-roll";
  private final AgilityMoves.RollSpotter rolls = new AgilityMoves.RollSpotter();
  private final Map<UUID, Long> stanceUntil = playerState();

  public ShieldRoll(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_chestplate"));
    requires(Untouchable.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().stanceTicksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0
        && BlockingShields.isShield(player.inventory().offHand())) {
      rolls.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && rolls.rolled(e) >= 0D) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!stanceUntil.isEmpty() && e.entity() instanceof PlayerRef player && e.damager() instanceof ProjectileRef
        && AgilityMoves.now() <= stanceUntil.getOrDefault(player.uuid(), Long.MIN_VALUE)) {
      e.setDamage(e.damage() * (1D - getConfig().projectileCut));
      cue(e.damager().location(), AgilityMoves.cue(CUE_DEFLECT, this), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> { });
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long ticks = byLevel(getConfig().stanceTicksByLevel, use.level());
    stanceUntil.put(player.uuid(), AgilityMoves.now() + ticks);
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE,
        getConfig().knockbackResistance, AttributeOperation.ADD_VALUE, ticks);
    if (LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(LAYER_WARD).item(player.inventory().offHand()).forTicks((int) ticks));
    }
    cue(player.location(), AgilityMoves.cue(CUE_WARD, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      MotionRigs.plating(this, player.location(), Id.minecraft("spruce_planks"), false, 14, FxKind.AESTHETIC, player);
      fx.sound(Sounds.ITEM_ARMOR_EQUIP_NETHERITE, 0.7F, 1.1F);
    });
    return Outcome.lasting(player, (int) ticks);
  }

  @ConfigDescription("A roll with a shield in the off hand comes up into Bastion Stance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the stance holds at levels 1, 2 and 3.", impact = "Higher values keep you braced longer.")
    long[] stanceTicksByLevel = {40L, 60L, 80L};
    @ConfigDoc(value = "Knockback resistance in the stance, from 0 to 1.", impact = "Higher values keep you planted.")
    double knockbackResistance = 0.8D;
    @ConfigDoc(value = "Share of projectile damage the stance takes off.", impact = "Higher values blunt more shots.")
    double projectileCut = 0.4D;
  }
}
