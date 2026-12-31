package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.axe.AxeShieldSplitter;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/**
 * Agility leading Axes, third ability: an axe hit that lands while you fall within two seconds of a Skyrunner move hits
 * harder, fills the target's armor shred at once and knocks a raised shield out.
 */
public final class FellingBlow extends PairAbility<FellingBlow.Config> {
  private static final Id CUE_BLOW = Id.adapt("agility/felling_blow");
  private static final Id SHIELD = Id.minecraft("shield");
  private static final String SLOT = "felling-blow";
  private static final Set<AgilityMoves.MoveKind> LAUNCHES = Set.of(AgilityMoves.MoveKind.DASH,
      AgilityMoves.MoveKind.WALL_JUMP, AgilityMoves.MoveKind.AIR_JUMP, AgilityMoves.MoveKind.SUPER_JUMP);

  public FellingBlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageBonusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().fallbackArmorByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().shieldTicks * 50L, 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target) || e.isCancelled()
        || getActiveLevel(player) <= 0 || !ItemKinds.isAxe(player.inventory().mainHand()) || player.isOnGround()
        || player.fallDistance() <= 0F || !launched(player)) {
      return;
    }
    if (getActiveDamageLevel(player, target) > 0) {
      fire(player, target, target.location(), false, e);
    }
  }

  private boolean launched(PlayerRef player) {
    AgilityMoves.Move last = AgilityMoves.lastMove(player);
    return last != null && LAUNCHES.contains(last.kind()) && AgilityMoves.now() - last.tick() <= getConfig().windowTicks;
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    e.setDamage(e.damage() * (1D + byLevel(getConfig().damageBonusByLevel, level)));
    shred(player, target, level);
    boolean split = splitShield(player, target, e.damage());
    cue(target.location().add(0D, 1D, 0D), new FxCue(CUE_BLOW, AgilityMoves.args(this).flag("split", split).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 10, 0.4D, 0.5D, 0.4D, 0.1D, 0D)
            .sound(split ? Sounds.ITEM_SHIELD_BREAK : Sounds.BLOCK_WOOD_BREAK, 0.8F, 0.9F));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** Fills Sundering Cleave's stacks when the attacker holds it, else strips armor for a while. */
  private void shred(PlayerRef player, LivingRef target, int level) {
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (cleave != null && cleave.getActiveLevel(player) > 0
        && cleave.applyStacks(player, target, Integer.MAX_VALUE, getConfig().shredTicks)) {
      return;
    }
    AdaptAttributeService.get().applyTimed(target, getId().toString(), SLOT, Attributes.ARMOR,
        -byLevel(getConfig().fallbackArmorByLevel, level), AttributeOperation.ADD_VALUE, getConfig().shredTicks);
    if (LayerPort.current().available()) {
      LayerPort.current().show(target, LayerSpec.of(AgilityMotionIds.LAYER_SHRED).forTicks((int) getConfig().shredTicks));
    }
  }

  /** Disables a raised shield and wears it by the extra share; the shield keeps at least one point of durability. */
  private boolean splitShield(PlayerRef player, LivingRef target, double damage) {
    if (!AxeShieldSplitter.disable(player, target, getConfig().shieldTicks)) {
      return false;
    }
    int extra = (int) Math.round((Math.floor(damage) + 1D) * (getConfig().shieldWearFactor - 1D));
    for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.OFF_HAND, EquipmentSlot.MAIN_HAND}) {
      ItemRef shield = target.equipment(slot);
      if (shield != null && SHIELD.equals(shield.type())) {
        int room = Math.max(0, shield.maxDamage() - shield.damage() - 1);
        shield.setDamage(shield.damage() + Math.min(extra, room));
        target.setEquipment(slot, shield);
        break;
      }
    }
    return true;
  }

  @ConfigDescription("An axe hit landed while falling from a Skyrunner move hits harder, fills armor shred and knocks out a shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage share of the felling hit at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageBonusByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Armor taken off at levels 1, 2 and 3 when you do not hold Sundering Cleave.", impact = "Higher values leave targets softer.")
    double[] fallbackArmorByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks the shred lasts.", impact = "Higher values keep armor cracked longer.")
    long shredTicks = 120L;
    @ConfigDoc(value = "Ticks after a Skyrunner move the blow is armed.", impact = "Higher values give more time to land it.")
    long windowTicks = 40L;
    @ConfigDoc(value = "Ticks a struck shield stays down.", impact = "Higher values leave blockers open longer.")
    int shieldTicks = 100;
    @ConfigDoc(value = "Multiple of the normal shield wear a struck shield takes.", impact = "Higher values wear shields down faster.")
    double shieldWearFactor = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
