package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Agility leading Axes, first ability: an air dash with an axe in hand carries you through creatures, each one you
 * pass taking a cleave hit and a sunder that cracks its armor. In the air with a charge left the left click is the dash
 * and the axe stays in hand; on the ground, or with no charge left, the same click throws the axe.
 */
public final class SplittingDash extends PairAbility<SplittingDash.Config> {
  private static final Id CUE_CLEAVE = Id.adapt("agility/splitting_dash");
  private static final String SLOT = "splitting-dash";
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);

  public SplittingDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  protected void onRuntimeActivated() {
    AxeThrow.yieldTo(getId(), this::dashes);
  }

  @Override
  public void unregister() {
    AxeThrow.yieldTo(getId(), null);
    super.unregister();
  }

  /** Whether the click now is a dash: airborne with an axe out and a charge left, or one the dash just spent. */
  private boolean dashes(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || player.isOnGround() || !ItemKinds.isAxe(player.inventory().mainHand())) {
      return false;
    }
    AgilityMoves.Move last = AgilityMoves.lastMove(player);
    boolean justDashed = last != null && last.kind() == AgilityMoves.MoveKind.DASH && last.tick() == AgilityMoves.now();
    return justDashed || AgilityMoves.airCharges(player) > 0;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().creaturesByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().damageShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0 && ItemKinds.isAxe(player.inventory().mainHand());
  }

  private void onDash(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double damage = player.attributeValue(Attributes.ATTACK_DAMAGE) * byLevel(getConfig().damageShareByLevel, use.level());
    PathSweep.follow(player, getConfig().sweepTicks, getConfig().reach, byLevel(getConfig().creaturesByLevel, use.level()),
        () -> !player.isOnGround() && ItemKinds.isAxe(player.inventory().mainHand()),
        (LivingRef target) -> cleave(player, target, damage));
    return Outcome.INSTANT;
  }

  private boolean cleave(PlayerRef player, LivingRef target, double damage) {
    if (getActiveDamageLevel(player, target) <= 0) {
      return false;
    }
    target.damage(damage, player);
    AdaptAttributeService.get().applyTimed(target, getId().toString(), SLOT, Attributes.ARMOR, -getConfig().sunderArmor,
        AttributeOperation.ADD_VALUE, getConfig().sunderTicks);
    if (LayerPort.current().available()) {
      LayerPort.current().show(target, LayerSpec.of(AgilityMotionIds.LAYER_SHRED).forTicks((int) getConfig().sunderTicks));
    }
    cue(target.location(), AgilityMoves.cue(CUE_CLEAVE, this), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.SWEEP_ATTACK, 1, 0D, 1D, 0D, 0D, 0D)
        .sound(Sounds.ITEM_AXE_STRIP, 0.7F, 0.8F));
    return true;
  }

  @ConfigDescription("An air dash with an axe passes through creatures, cleaving and sundering each one.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Creatures one dash cuts through at levels 1, 2 and 3.", impact = "Higher values cleave more of a crowd.")
    int[] creaturesByLevel = {2, 3, 4};
    @ConfigDoc(value = "Cleave hit as a share of your attack damage at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Armor one sunder takes off a creature.", impact = "Higher values leave targets softer.")
    double sunderArmor = 2D;
    @ConfigDoc(value = "Ticks a sunder lasts.", impact = "Higher values keep armor cracked longer.")
    long sunderTicks = 100L;
    @ConfigDoc(value = "Ticks after the dash it still cuts through creatures.", impact = "Higher values reach further along the dash.")
    int sweepTicks = 10;
    @ConfigDoc(value = "How close a creature must come to be cut, in blocks.", impact = "Higher values cut wider.")
    double reach = 1.4D;
  }
}
