package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Hunter leading Stealth, second ability: the speed burst Blood Frenzy gives after a hit leaves a smoke cloud behind
 * you, spending one gunpowder. Mobs inside lose track of players and cannot pick them up.
 */
public final class SmokeFlight extends PairAbility<SmokeFlight.Config> {
  private static final Id GUNPOWDER = Id.minecraft("gunpowder");
  private static final List<Cloud> CLOUDS = new CopyOnWriteArrayList<>();

  public SmokeFlight(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gunpowder"));
    setInterval(500);
    requires(BloodFrenzy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().cloudRadius, 0), 1);
  }

  /** Whether {@code at} is inside a live smoke cloud. */
  public static boolean inCloud(Loc at) {
    long now = System.currentTimeMillis();
    for (Cloud cloud : CLOUDS) {
      if (cloud.until() > now && cloud.center().sameWorld(at)
          && cloud.center().distanceSquared(at) <= cloud.radius() * cloud.radius()) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && HunterKit.reacts(player, BloodFrenzy.ID) && player.inventory().contains(GUNPOWDER, 1)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!player.inventory().contains(GUNPOWDER, 1) || CLOUDS.size() >= getConfig().maxClouds) {
      return Outcome.MISSED;
    }
    player.inventory().removeItem(GUNPOWDER, 1);
    boolean field = FieldPort.current().available() && FieldPort.current().open(use.center(),
        FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, getConfig().cloudRadius)
            .shape(FieldSpec.Shape.SPHERE, getConfig().cloudRadius)
            .lifetimeTicks((int) (getConfig().cloudMillis / 50L))
            .owner(player)
            .blocksSight()
            .args(StealthFx.shellless(FxArgs.EMPTY))
            .build()).isPresent();
    if (field) {
      StealthFx.smokeScreen(this, use.center(), getConfig().cloudRadius, (int) (getConfig().cloudMillis / 50L), FxArgs.EMPTY, player);
    }
    Cloud cloud = new Cloud(use.center(), getConfig().cloudRadius, System.currentTimeMillis() + getConfig().cloudMillis, field);
    CLOUDS.add(cloud);
    blind(cloud);
    return Outcome.INSTANT;
  }

  @Override
  public boolean hasTickDemand() {
    return !CLOUDS.isEmpty();
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (Cloud cloud : CLOUDS) {
      if (cloud.until() <= now || cloud.center().world() == null) {
        CLOUDS.remove(cloud);
      } else {
        AdaptApi.scheduler().runAt(cloud.center(), () -> blind(cloud));
      }
    }
  }

  private void blind(Cloud cloud) {
    if (!cloud.field()) {
      fx(cloud.center(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, null)
          .particle(Particles.CAMPFIRE_COSY_SMOKE, 10, cloud.radius() / 2D, 0.6D, cloud.radius() / 2D, 0.01D, 0D);
    }
    double radius = cloud.radius();
    for (EntityRef entity : cloud.center().world().nearbyEntities(cloud.center().position(), radius, radius, radius)) {
      if (entity instanceof MobRef mob && mob.target() instanceof PlayerRef) {
        LoseTarget.drop(mob);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    LivingRef target = e.target();
    if (target instanceof PlayerRef && !CLOUDS.isEmpty() && inCloud(e.entity().location())) {
      e.setCancelled(true);
    }
  }

  @Override
  public void unregister() {
    CLOUDS.clear();
    super.unregister();
  }

  private record Cloud(Loc center, double radius, long until, boolean field) {
  }

  @ConfigDescription("Blood Frenzy's burst after a hit leaves a smoke cloud that blinds mobs, for one gunpowder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the smoke cloud, in blocks.", impact = "Higher values hide a wider area.")
    double cloudRadius = 3D;
    @ConfigDoc(value = "How long the smoke cloud lasts, in milliseconds.", impact = "Higher values keep the cloud up longer.")
    long cloudMillis = 6_000L;
    @ConfigDoc(value = "Smoke clouds on the server at once.", impact = "Lower values bound the work of the clouds.")
    int maxClouds = 32;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 24_000L, 18_000L};
    }
  }
}
