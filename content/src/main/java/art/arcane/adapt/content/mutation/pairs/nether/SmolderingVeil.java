package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeLeech;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Stealth, first ability: while you burn you trail a Smoke Pellet cloud now and then, with no gunpowder
 * spent. Mobs inside the cloud lose track of you.
 */
public final class SmolderingVeil extends PairAbility<SmolderingVeil.Config> {
  private static final Rgb SMOLDER = new Rgb(112, 74, 52);
  private final Map<UUID, Cloud> clouds = new ConcurrentHashMap<>();

  public SmolderingVeil(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gunpowder"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(cooldownMillis(level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().cloudMillisByLevel, level), 0), 2);
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && NetherBlazeLeech.isFireDamage(e) && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    if (clouds.isEmpty() || !(e.target() instanceof PlayerRef player)) {
      return;
    }
    Cloud cloud = clouds.get(player.uuid());
    if (cloud != null && cloud.covers(e.entity(), getConfig().radius)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    clouds.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void hide(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() && getActiveLevel(player) > 0 && NetherKit.kindled(player)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().cloudMillisByLevel, use.level());
    Loc center = player.location();
    clouds.put(player.uuid(), new Cloud(center, System.currentTimeMillis() + millis));
    double radius = getConfig().radius;
    for (EntityRef nearby : player.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (nearby instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
        LoseTarget.drop(mob);
      }
    }
    if (NetherKit.smoke(this, center.add(0D, 0.6D, 0D), NetherDeclarations.Cues.SMOLDER, SMOLDER, radius,
        (int) (millis / 50L), player).isPresent()) {
      return Outcome.lasting(player, (int) (millis / 50L));
    }
    fx(center.add(0D, 0.42D, 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, player)
        .burst(Particles.ASH, 3, radius * 0.23D)
        .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.22F, 0.88F);
    return Outcome.lasting(player, (int) (millis / 50L));
  }

  private record Cloud(Loc center, long until) {
    boolean covers(EntityRef entity, double radius) {
      return System.currentTimeMillis() <= until && entity.location().sameWorld(center)
          && entity.location().distanceSquared(center) <= radius * radius;
    }
  }

  @ConfigDescription("Crouch in the Nether or under Fire Resistance to drop smoke and lose nearby pursuers. Fire damage also triggers the cloud.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long each cloud lasts, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values hide you longer.")
    long[] cloudMillisByLevel = {2000L, 2000L, 3000L};
    @ConfigDoc(value = "Radius of a cloud in blocks.", impact = "Higher values hide you from mobs further away.")
    double radius = 3D;

    public Config() {
      cooldownMillisByLevel = new long[]{6000L, 4000L, 3000L};
    }
  }
}
