package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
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
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Axes, third ability: a recovery jump after a hit, axe in hand, makes your next axe hit within a short
 * window a shield splitting blow that hits harder and holds a raised shield down longer.
 */
public final class RisingHew extends PairAbility<RisingHew.Config> {
  private static final Id CUE_HEW = Id.adapt("agility/rising_hew");
  private static final Id LAYER_GLINT = LayerLook.declare(Id.adapt("agility/hew_glint"), LayerLook.item(LayerLook.Anchor.HAND));
  private static final Id SHIELD = Id.minecraft("shield");
  private final AgilityMoves.KipSpotter kips = new AgilityMoves.KipSpotter(this, this::watchesKip, this::onKip);
  private final Map<UUID, Long> armedAt = playerState();

  public RisingHew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bonusDamageByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().shieldTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerMoveEvent e) {
    kips.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerMoveEvent e) {
    kips.after(e);
  }

  private boolean watchesKip(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onKip(PlayerRef player) {
    if (ItemKinds.isAxe(player.inventory().mainHand())) {
      armedAt.put(player.uuid(), AgilityMoves.now());
      if (LayerPort.current().available()) {
        LayerPort.current().show(player, LayerSpec.of(LAYER_GLINT).item(player.inventory().mainHand())
            .forTicks((int) getConfig().windowTicks));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || armedAt.isEmpty()
        || !ItemKinds.isAxe(player.inventory().mainHand())) {
      return;
    }
    Long at = armedAt.remove(player.uuid());
    if (at != null && AgilityMoves.now() - at <= getConfig().windowTicks && getActiveLevel(player) > 0) {
      fire(player, e.entity(), e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + byLevel(getConfig().bonusDamageByLevel, use.level()));
    LayerPort.current().hide(use.player(), LAYER_GLINT);
    boolean split = e.entity() instanceof PlayerRef raised && raised.isBlocking();
    if (e.entity() instanceof PlayerRef blocker && blocker.isBlocking()) {
      int ticks = (int) byLevel(getConfig().shieldTicksByLevel, use.level());
      blocker.setCooldown(SHIELD, Math.max(blocker.cooldownTicks(SHIELD), ticks));
    }
    cue(e.entity().location(), new FxCue(CUE_HEW, AgilityMoves.args(this).flag("split", split).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .burst(Particles.CRIT, 10, 0.4D)
        .chord(Sounds.ITEM_SHIELD_BREAK, 0.7F, 0.9F, Sounds.ITEM_AXE_STRIP, 0.5F, 0.7F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A recovery jump with an axe arms your next axe hit as a shield splitting blow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bonus damage of the armed hit at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] bonusDamageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Ticks a struck shield stays down at levels 1, 2 and 3.", impact = "Higher values leave blockers open longer.")
    long[] shieldTicksByLevel = {60L, 80L, 100L};
    @ConfigDoc(value = "Ticks after the jump the next axe hit is armed.", impact = "Higher values give more time to land it.")
    long windowTicks = 40L;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 9_000L};
    }
  }
}
