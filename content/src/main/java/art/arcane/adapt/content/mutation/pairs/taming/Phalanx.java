package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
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
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Blocking, second ability: while your shield is up, or your Living Wall stands, your pets near you take
 * much less damage and no knockback. Planting the wall pulls the pack behind it.
 */
public final class Phalanx extends PairAbility<Phalanx.Config> {
  private static final int LINK_PERIOD_TICKS = 10;
  private static final double ROW_GAP = 1.2D;
  private static final double PET_GAP = 1.1D;

  private final Map<UUID, Long> braced = new ConcurrentHashMap<>();
  private final Map<UUID, Loop> loops = playerState();
  private Subscription wallHook = Subscription.NONE;

  public Phalanx(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
    requires(LivingWall.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().pullRadius, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    wallHook = LivingWall.onWall(new LivingWall.WallListener() {
      @Override
      public void planted(PlayerRef owner, List<BlockRef> glass) {
        pull(owner);
      }

      @Override
      public void lifted(PlayerRef owner, boolean pickedUp) {
      }
    });
  }

  @Override
  public void unregister() {
    wallHook.cancel();
    braced.clear();
    loops.values().forEach((Loop loop) -> loop.task().cancel());
    loops.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef pet)) {
      return;
    }
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || getActiveLevel(owner) <= 0 || !requirementsMet(owner)) {
      return;
    }
    int level = getActiveLevel(owner);
    if (cover(owner, pet, level) > 0D) {
      fire(owner, null, pet.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    Long at = braced.get(e.entity().uuid());
    if (at != null && System.currentTimeMillis() - at <= getConfig().braceMillis) {
      e.setCancelled(true);
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef owner = e.player();
    if (e.action().isRightClick() && getActiveLevel(owner) > 0 && BlockingShields.held(this, owner)) {
      startLinks(owner);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef owner = use.player();
    if (e == null || !(e.entity() instanceof LivingRef pet)) {
      return Outcome.MISSED;
    }
    double share = cover(owner, pet, use.level());
    if (share <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - share));
    long now = System.currentTimeMillis();
    braced.put(pet.uuid(), now);
    if (braced.size() > 256) {
      braced.values().removeIf((Long at) -> now - at > getConfig().braceMillis);
    }
    cue(pet.location().add(0D, pet.height() * 0.5D, 0D), new FxCue(TamingDeclarations.CUE_PHALANX,
            FxArgs.builder().text("kind", "block").build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback.sound(Sounds.ITEM_SHIELD_BLOCK, 0.5F, 1.3F));
    startLinks(owner);
    return Outcome.QUIET;
  }

  /** The share of a hit taken off {@code pet}, 0 when it is not covered. */
  private double cover(PlayerRef owner, LivingRef pet, int level) {
    if (!pet.location().sameWorld(owner.location())) {
      return 0D;
    }
    double distance = Math.sqrt(pet.location().distanceSquared(owner.location()));
    boolean shield = owner.isBlocking() && BlockingShields.held(this, owner)
        && distance <= byLevel(getConfig().radiusByLevel, level);
    boolean wall = wallStands(owner) && distance <= getConfig().pullRadius;
    return shield || wall ? byLevel(getConfig().reductionByLevel, level) : 0D;
  }

  private boolean wallStands(PlayerRef owner) {
    LivingWall wall = owned(LivingWall.ID, LivingWall.class);
    return wall != null && wall.span(owner.uuid()) != null;
  }

  /** Sets the pack down on the owner's side of the wall just planted. */
  private void pull(PlayerRef owner) {
    int level = getActiveLevel(owner);
    LivingWall wall = owned(LivingWall.ID, LivingWall.class);
    LivingWall.Span span = wall == null ? null : wall.span(owner.uuid());
    if (level <= 0 || !requirementsMet(owner) || span == null) {
      return;
    }
    Vec3 facing = span.facing().withY(0D);
    if (facing.lengthSquared() < 1.0E-4D) {
      return;
    }
    Vec3 front = facing.normalize();
    Vec3 side = new Vec3(-front.z(), 0D, front.x());
    List<LivingRef> pets = new ArrayList<>(TamePets.combatPets(owner, getConfig().pullRadius));
    int placed = 0;
    for (LivingRef pet : pets) {
      if (placed >= getConfig().maxPulled || !pet.location().sameWorld(span.center())) {
        continue;
      }
      Vec3 offset = pet.location().position().subtract(span.center().position()).withY(0D);
      if (offset.dot(front) < 0D) {
        continue;
      }
      int row = placed / getConfig().perRow;
      int column = placed % getConfig().perRow;
      double lateral = (column - (getConfig().perRow - 1) / 2D) * PET_GAP;
      Vec3 behind = front.multiply(-(getConfig().behindDepth + row * ROW_GAP)).add(side.multiply(lateral));
      Loc spot = span.center().add(behind.x(), 0D, behind.z());
      placed++;
      AdaptApi.scheduler().runEntity(pet, () -> {
        if (pet.isValid() && !pet.isDead() && SafeTeleport.moveEntity(this, owner, pet, spot)) {
          cue(spot.add(0D, 0.5D, 0D), new FxCue(TamingDeclarations.CUE_PHALANX, FxArgs.builder().text("kind", "pull").build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
              (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 3, 0.2D).sound(Sounds.ITEM_SHIELD_BLOCK, 0.3F, 1.5F));
        }
      });
    }
    startLinks(owner);
  }

  /** Links the owner to each covered pet every few ticks while the shield is up or the wall stands. */
  private void startLinks(PlayerRef owner) {
    if (loops.containsKey(owner.uuid())) {
      return;
    }
    int[] idle = {0};
    TaskHandle task = AdaptApi.scheduler().repeatEntity(owner, () -> link(owner, idle), LINK_PERIOD_TICKS,
        LINK_PERIOD_TICKS, () -> loops.remove(owner.uuid()));
    loops.put(owner.uuid(), new Loop(task));
  }

  private void link(PlayerRef owner, int[] idle) {
    int level = getActiveLevel(owner);
    List<LivingRef> covered = new ArrayList<>();
    if (owner.isOnline() && level > 0) {
      for (LivingRef pet : TamePets.near(owner, getConfig().pullRadius)) {
        if (cover(owner, pet, level) > 0D) {
          covered.add(pet);
        }
      }
    }
    idle[0] = covered.isEmpty() ? idle[0] + 1 : 0;
    if (idle[0] >= getConfig().linkIdleRuns) {
      Loop loop = loops.remove(owner.uuid());
      if (loop != null) {
        loop.task().cancel();
      }
      return;
    }
    for (LivingRef pet : covered) {
      Vec3 to = pet.location().position().add(0D, pet.height() * 0.6D, 0D);
      cue(owner.location().add(0D, 1D, 0D), new FxCue(TamingDeclarations.CUE_PHALANX, FxArgs.builder()
              .text("kind", "link").vector("to", to).build()), FxPriority.TRAIL, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> fallback.line(Particles.ENCHANT, to.x() - owner.location().x(),
              to.y() - owner.location().y() - 1D, to.z() - owner.location().z(), 6));
    }
  }

  private record Loop(TaskHandle task) {
  }

  @ConfigDescription("While your shield is up or your Living Wall stands, pets near you take less damage and no knockback; planting the wall pulls the pack behind it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of damage taken off covered pets at levels 1, 2 and 3.", impact = "Higher values make the pack tougher.")
    double[] reductionByLevel = {0.4D, 0.55D, 0.7D};
    @ConfigDoc(value = "How far from you a pet is covered while your shield is up, in blocks, at levels 1, 2 and 3.", impact = "Higher values cover a wider pack.")
    double[] radiusByLevel = {8D, 10D, 12D};
    @ConfigDoc(value = "How far a pet can be and still be pulled behind a planted wall or covered while it stands, in blocks.", impact = "Higher values reach pets farther away.")
    double pullRadius = 16D;
    @ConfigDoc(value = "Most pets one plant pulls.", impact = "Higher values pull bigger packs.")
    int maxPulled = 12;
    @ConfigDoc(value = "How far behind the wall the first row of pets is set down, in blocks.", impact = "Higher values leave more room behind the wall.")
    double behindDepth = 1.5D;
    @ConfigDoc(value = "Pets set down side by side in one row.", impact = "Higher values make a wider row.")
    int perRow = 4;
    @ConfigDoc(value = "How long after a covered hit knockback is cancelled, in milliseconds.", impact = "Higher values cover late knockback.")
    long braceMillis = 250L;
    @ConfigDoc(value = "Link checks in a row with no covered pet before the links stop.", impact = "Higher values keep checking longer after the shield drops.")
    int linkIdleRuns = 2;
  }
}
