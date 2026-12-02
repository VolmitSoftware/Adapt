package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Ranged leading Hunter, second ability: with a Snare Line snare in the off hand, a fully drawn arrow carries it; a mob
 * it hits is snared in place, and a miss arms the snare where the arrow lands.
 */
public final class SnareBolt extends PairAbility<SnareBolt.Config> {
  private static final ProjectileMemo<Integer> CARRIED = ProjectileMemo.create();
  private static final int SNARE_LIMIT = 64;
  private final List<Armed> armed = new CopyOnWriteArrayList<>();

  public SnareBolt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  public boolean hasTickDemand() {
    return !armed.isEmpty();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || !ArrowShots.fullDraw(e) || !HunterSnares.isSnareItem(player.inventory().offHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    Integer level = CARRIED.get(e.projectile());
    PlayerRef player = level == null || e.isCancelled() ? null : ArrowShots.owner(e.projectile(), getConfig().projectiles);
    if (player == null) {
      return;
    }
    CARRIED.remove(e.projectile());
    int ticks = byLevel(getConfig().holdTicksByLevel, level);
    if (e.hitEntity() instanceof LivingRef target) {
      if (canDamageTarget(player, target)) {
        hold(target, ticks, player);
      }
      return;
    }
    if (armed.size() < SNARE_LIMIT) {
      armed.add(new Armed(e.projectile().location(), player, ticks, AdaptApi.clock().tick() + getConfig().armedTicks));
      BlockRef landing = e.projectile().location().world().blockAt(e.projectile().location());
      if (HunterFidelity.registered() && landing.isAir()
          && HunterFidelity.SNARE.place(landing, getConfig().armedTicks)) {
        return;
      }
      GearRigs.halo(this, e.projectile().location(), Vec3.UP, 1.0D, 0.6D, Id.minecraft("brown_wool"), 8, FxKind.AESTHETIC, player, GearRigs.EVERYONE);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    PlayerRef player = use.player();
    ItemRef snare = player.inventory().offHand();
    if (shot == null || !HunterSnares.isSnareItem(snare)) {
      return Outcome.MISSED;
    }
    ArrowShots.tip(ArrowShots.arrow(shot), snare);
    if (player.gameMode() != GameMode.CREATIVE) {
      snare.setAmount(snare.amount() - 1);
      player.inventory().setOffHand(snare.amount() <= 0 ? AdaptApi.platform().host().items().empty() : snare);
    }
    CARRIED.set(ArrowShots.arrow(shot), use.level());
    return Outcome.INSTANT;
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().tick();
    Iterator<Armed> it = armed.iterator();
    while (it.hasNext()) {
      Armed snare = it.next();
      if (now > snare.untilTick() || !snare.owner().isOnline()) {
        armed.remove(snare);
        continue;
      }
      AdaptApi.scheduler().runAt(snare.at(), () -> spring(snare));
    }
  }

  private void spring(Armed snare) {
    double radius = getConfig().triggerRadius;
    for (EntityRef entity : snare.at().world().nearbyEntities(snare.at().position(), radius, radius, radius)) {
      if (entity instanceof LivingRef mob && mob.has(EntityTrait.MONSTER) && !mob.isDead() && armed.remove(snare)) {
        BlockRef block = snare.at().world().blockAt(snare.at());
        if (HunterFidelity.SNARE.is(block)) {
          HunterFidelity.SNARE.setState(block, "sprung", 1);
        }
        hold(mob, snare.holdTicks(), snare.owner());
        return;
      }
    }
  }

  private void hold(LivingRef target, int ticks, PlayerRef owner) {
    AdaptAttributeService.get().applyTimed(target, getId().toString(), "snare", Attributes.MOVEMENT_SPEED, -1D,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    target.setVelocity(Vec3.ZERO);
    cue(target, new FxCue(HunterFidelity.CUE_SNARE_SNAP, FxArgs.builder().integer("ticks", ticks).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter emitter) -> GearRigs.halo(this, target.location().add(0D, 0.2D, 0D), Vec3.UP, 0.9D, 0.45D, Id.minecraft("brown_wool"), 10,
            FxKind.AESTHETIC, owner, GearRigs.FALLBACK));
  }

  private record Armed(Loc at, PlayerRef owner, int holdTicks, long untilTick) {
  }

  @ConfigDescription("A fully drawn arrow carries the snare in your off hand, holding what it hits or arming where it lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Ticks a snared mob is held at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    int[] holdTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Ticks an armed snare waits for a mob.", impact = "Higher values keep missed snares set longer.")
    int armedTicks = 600;
    @ConfigDoc(value = "Blocks from an armed snare within which a hostile mob sets it off.", impact = "Higher values catch mobs passing farther off.")
    double triggerRadius = 1D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
