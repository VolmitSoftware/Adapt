package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Golemancy leading Kinetics, second ability: an iron golem's punch throws a small Windburst away from you. */
public final class GroundPound extends PairAbility<GroundPound.Config> {
  /** The throw lands on the mobs' next tick: the server knocks the struck mob back right after the damage event. */
  private static final long THROW_DELAY_TICKS = 1L;
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public GroundPound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gunpowder"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    golems.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.hit(e, true);
    if (hit == null || hit.golem().body() != GolemBody.IRON || hit.other() instanceof PlayerRef) {
      return;
    }
    int level = getActiveLevel(hit.owner());
    if (level <= 0 || !golems.ready(hit.golem().id(), System.currentTimeMillis())) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.body().location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    Golems.Hit hit = context(Golems.Hit.class);
    LivingRef struck = use.target();
    if (hit == null || struck == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    golems.start(hit.golem().id(), System.currentTimeMillis(), byLevel(getConfig().golemCooldownMillisByLevel, use.level()));
    double speed = byLevel(getConfig().blocksByLevel, use.level()) * getConfig().speedPerBlock;
    Loc from = owner.location().sameWorld(struck.location()) ? owner.location() : hit.body().location();
    for (LivingRef mob : pack(owner, struck)) {
      Vec3 away = mob.location().position().subtract(from.position());
      Vec3 flat = new Vec3(away.x(), 0D, away.z());
      Vec3 push = flat.length() < 1.0E-3D ? new Vec3(0D, 0D, 0D) : flat.normalize().multiply(speed);
      Vec3 throwing = push.add(0D, getConfig().lift, 0D);
      AdaptApi.scheduler().runEntity(mob, () -> mob.setVelocity(throwing), THROW_DELAY_TICKS);
    }
    if (!ShockPort.current().shock(struck.location(), new ShockSpec(getConfig().packRadius, speed, 6, owner))) {
      fx(struck.location(), FxPriority.COMBAT, FxKind.AESTHETIC, owner).burst(Particles.GUST, 3, 0.4D);
    }
    return Outcome.INSTANT;
  }

  /** The struck mob and up to a few hostile neighbours of it. */
  private List<LivingRef> pack(PlayerRef owner, LivingRef struck) {
    List<LivingRef> pack = new ArrayList<>();
    pack.add(struck);
    double r = getConfig().packRadius;
    for (EntityRef near : struck.nearbyEntities(r, r, r)) {
      if (pack.size() > getConfig().maxNeighbours) {
        break;
      }
      if (near instanceof LivingRef mob && !(near instanceof PlayerRef) && !mob.isDead() && mob.tameOwner() == null
          && Golems.of(mob).isEmpty() && canPVE(owner, mob)) {
        pack.add(mob);
      }
    }
    return pack;
  }

  @ConfigDescription("Your iron golems' punches throw what they hit, and the pack around it, away from you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "About how far a punched mob is thrown at levels 1, 2 and 3, in blocks.", impact = "Higher values scatter packs farther.")
    double[] blocksByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Time each golem waits between two throwing punches at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let golems throw more often.")
    long[] golemCooldownMillisByLevel = {6_000L, 5_000L, 4_000L};
    @ConfigDoc(value = "Sideways speed given per block of throw.", impact = "Higher values throw farther for the same block count.")
    double speedPerBlock = 0.16D;
    @ConfigDoc(value = "Upward speed given to each thrown mob.", impact = "Higher values toss mobs higher.")
    double lift = 0.35D;
    @ConfigDoc(value = "Blocks around the punched mob within which its pack is thrown too.", impact = "Higher values scatter wider packs.")
    double packRadius = 2.5D;
    @ConfigDoc(value = "Most other mobs thrown with the punched one.", impact = "Higher values throw bigger packs.")
    int maxNeighbours = 3;
  }
}
