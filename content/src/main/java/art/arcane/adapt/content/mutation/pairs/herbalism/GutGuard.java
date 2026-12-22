package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.ShieldDisableEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Herbalism leading Blocking, second ability: an axe or any other disabling blow no longer knocks the raised shield
 * down; it costs food above Iron Stomach's floor instead, and at the floor the shield drops as usual. While the shield
 * is up, hits that get round it are paid by Iron Stomach at a larger share.
 */
public final class GutGuard extends PairAbility<GutGuard.Config> {
  static final String CUE = "gut_guard";
  private static final Id BREAD = Id.minecraft("bread");
  private static final double MOUTH = 1.45D;

  private Subscription share = Subscription.NONE;

  public GutGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cake"));
    requires(IronStomach.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().disableFoodByLevel, level), 0), 1);
    statLore(v, "+" + Format.pc(byLevel(getConfig().shareBonusByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    share = HerbalismHungerShield.onShare(this::share);
  }

  @Override
  public void unregister() {
    share.cancel();
    super.unregister();
  }

  /** Iron Stomach's share for a hit that got round the raised shield: the base plus this level's bonus. */
  private double share(PlayerRef player, EntityDamageEvent hit, double base) {
    if (!player.isBlocking() || hit.blockedDamage() > 0D || hit.damage() <= 0D || !BlockingShields.held(this, player)) {
      return base;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !requirementsMet(player)) {
      return base;
    }
    // A share of 1 or more is read as a full override, which would skip Iron Stomach's cap.
    return Math.min(base + byLevel(getConfig().shareBonusByLevel, level), Math.nextDown(1D));
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(ShieldDisableEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && player.isBlocking()) {
      fire(player, e.attacker(), player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ShieldDisableEvent e = context(ShieldDisableEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double food = byLevel(getConfig().disableFoodByLevel, use.level());
    if (!HerbalismHungryHippo.drain(player, this, food, HerbalismHungerShield.MIN_FOOD)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    addStat(player, "herbalism.gut-guard.disables-eaten", 1);
    cue(player, food);
    return Outcome.QUIET;
  }

  /** The shield rings low and crumbs fall from the player's mouth. */
  private void cue(PlayerRef player, double food) {
    boolean main = BlockingShields.isShield(player.inventory().mainHand())
        && !BlockingShields.isShield(player.inventory().offHand());
    Vec3 mouth = new Vec3(0D, MOUTH, 0D);
    Loc shield = FxAnchors.shield(player, main ? Hand.MAIN_HAND : Hand.OFF_HAND);
    Vec3 rim = shield.position().subtract(player.location().position());
    FxArgs args = FxArgs.builder().number("food", food).flag("main", main).build();
    HerbalismFidelity.cue(this, (EntityRef) player, CUE, args, FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.itemCrack(AdaptApi.platform().host().items().create(BREAD, 1)),
                Math.max(1, (int) Math.round(food)), mouth.x(), mouth.y(), mouth.z(), 0.1D, 0.03D)
            .particle(Particles.CRIT, 3, rim.x(), rim.y(), rim.z(), 0.15D, 0.05D)
            .chord(Sounds.ITEM_SHIELD_BLOCK, 0.9F, (float) getConfig().ringPitch, Sounds.ENTITY_GENERIC_EAT, 0.4F, 0.9F));
  }

  @ConfigDescription("Axe blows no longer disable your raised shield; they cost food instead, and hits that get round the shield are eaten by Iron Stomach.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Food and saturation one prevented disable costs at levels 1, 2 and 3; at Iron Stomach's floor the shield is disabled as usual.", impact = "Lower values keep the guard up through more blows.")
    double[] disableFoodByLevel = {4D, 3D, 2D};
    @ConfigDoc(value = "Share Iron Stomach adds to a hit that gets round your raised shield at levels 1, 2 and 3, never past its own cap.", impact = "Higher values pay more of flanking hits from food.")
    double[] shareBonusByLevel = {0.15D, 0.2D, 0.25D};
    @ConfigDoc(value = "Pitch of the shield's ring on a prevented disable.", impact = "Lower values ring deeper.")
    double ringPitch = 0.6D;
  }
}
