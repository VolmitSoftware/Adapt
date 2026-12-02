package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Ranged, second ability: with gunpowder in your off hand, a fully drawn arrow bursts into a Smoke
 * Pellet cloud where it lands, using one gunpowder.
 */
public final class SmokeArrow extends PairAbility<SmokeArrow.Config> {
  private final SmokeThrow smoke = new SmokeThrow(this, (PlayerRef cause, Loc center, double radius, int left) ->
      SmokeThrow.paint(fx(center, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, cause), radius));
  private final Map<UUID, UUID> arrows = new ConcurrentHashMap<>();

  public SmokeArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().sizeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef shot)
        || !ShotFilter.launcher(getConfig().launchers, e.bow()) || !ShotFilter.projectile(getConfig().projectiles, shot)
        || e.force() < getConfig().fullDraw || getActiveLevel(player) <= 0
        || !SmokeThrow.GUNPOWDER.equals(player.inventory().offHand().type())) {
      return;
    }
    if (arrows.size() > getConfig().maxTrackedArrows) {
      arrows.clear();
    }
    arrows.put(shot.uuid(), player.uuid());
    Fx.attach(this, shot, FxCue.of(StealthDeclarations.cue("smoke_trail")), FxKind.AESTHETIC, player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = StealthKit.online(arrows.remove(e.projectile().uuid()));
    if (player != null) {
      fire(player, null, e.projectile().location(), false, e.projectile().location());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    smoke.onTarget(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    smoke.forget(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc impact = context(Loc.class);
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    ItemRef off = inventory.offHand();
    if (impact == null || !SmokeThrow.GUNPOWDER.equals(off.type())) {
      return Outcome.MISSED;
    }
    if (off.amount() <= 1) {
      inventory.setOffHand(AdaptApi.platform().host().items().empty());
    } else {
      off.setAmount(off.amount() - 1);
      inventory.setOffHand(off);
    }
    smoke.release(player, impact.add(0, 0.5D, 0), SmokeThrow.RADIUS * byLevel(getConfig().sizeByLevel, use.level()));
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    smoke.close();
    arrows.clear();
    super.unregister();
  }

  @ConfigDescription("A fully drawn arrow with gunpowder in your off hand bursts into a smoke cloud where it lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Size of the arrow's cloud against a thrown pellet at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    double[] sizeByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Draw force that counts as a full draw, from 0 to 1.", impact = "Lower values let half-drawn shots smoke too.")
    double fullDraw = 0.95D;
    @ConfigDoc(value = "Arrows in flight tracked at once before the record is cleared.", impact = "Bounds memory.")
    int maxTrackedArrows = 512;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ANY);

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
