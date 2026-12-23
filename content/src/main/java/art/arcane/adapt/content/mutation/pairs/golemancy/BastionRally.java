package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.golem.GolemFormation;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBastionStance;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Blocking, third ability: while you hold Bastion Stance your golems close ranks round you, take less
 * damage, heal and shrug off knockback; lowering the shield bashes the ring outward.
 */
public final class BastionRally extends PairAbility<BastionRally.Config> {
  private static final double THREAT_REACH = 8D;
  private static final double FALLBACK_REACH = 32D;
  private static final long MILLIS_PER_TICK = 50L;
  private static final double BLOCKS_PER_SPEED = 2.2D;
  private static final double BASH_LIFT = 0.2D;
  private static final Id SHIELD_BLOCK = Id.minecraft("item.shield.block");
  private static final Id GOLEM_STEP = Id.minecraft("entity.iron_golem.step");
  private static final Id GOLEM_REPAIR = Id.minecraft("entity.iron_golem.repair");
  private final Map<UUID, Stance> stances = new ConcurrentHashMap<>();
  private final Map<UUID, Long> bashReadyAt = new ConcurrentHashMap<>();

  public BastionRally(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_door"));
    requires(BlockingBastionStance.ID);
    setInterval(100);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().regenByLevel, level), 0), 3);
  }

  @Override
  public void unregister() {
    for (UUID owner : List.copyOf(stances.keySet())) {
      release(owner);
    }
    bashReadyAt.clear();
    super.unregister();
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    release(e.player().uuid());
    bashReadyAt.remove(e.player().uuid());
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    int level = getActiveLevel(player);
    Stance stance = stances.get(player.uuid());
    if (level > 0 && holding(player)) {
      List<GolemHandle> inRange = Golems.near(player, byLevel(getConfig().radiusByLevel, level), (GolemHandle h) -> true);
      if (stance == null) {
        stance = new Stance();
        stances.put(player.uuid(), stance);
        fire(player, null, player.location(), Mutations.farmed(player, null), new Start(inRange));
      }
      rally(player, level, stance, inRange);
    } else if (stance != null) {
      end(player, level, stance);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Start start = context(Start.class);
    if (start != null) {
      return start.golems().isEmpty() ? Outcome.MISSED : Outcome.INSTANT;
    }
    Bash bash = context(Bash.class);
    return bash == null ? Outcome.MISSED : bash(use.player(), use.level(), bash.ring());
  }

  /** Pulls golems in range into Follow, heals them and keeps each one's brace cue current. */
  private void rally(PlayerRef player, int level, Stance stance, List<GolemHandle> inRange) {
    long now = AdaptApi.clock().millis();
    double seconds = Math.max(0D, now - stance.lastPulse) / 1000D;
    stance.lastPulse = now;
    Set<UUID> kept = new HashSet<>();
    for (GolemHandle handle : inRange) {
      MobRef body = handle.entity();
      kept.add(body.uuid());
      pull(stance, handle);
      if (body.health() < body.maxHealth()) {
        double heal = byLevel(getConfig().regenByLevel, level) * seconds;
        AdaptApi.scheduler().runEntity(body, () -> {
          body.heal(heal);
          healAccent(player, body);
        });
      }
      brace(player, stance, body, now);
    }
    for (Map.Entry<UUID, Brace> entry : List.copyOf(stance.braces.entrySet())) {
      if (!kept.contains(entry.getKey())) {
        entry.getValue().attach.end();
        stance.braces.remove(entry.getKey());
        restore(stance, entry.getKey());
      }
    }
  }

  /** A golem on another job comes to Follow for the stance and goes back to its own mode when the stance or range ends. */
  private void pull(Stance stance, GolemHandle handle) {
    UUID id = handle.entity().uuid();
    if (handle.mode() == GolemMode.FOLLOW || stance.pulled.containsKey(id)
        || !GolemMode.selectableFor(handle.state().cores()).contains(GolemMode.FOLLOW)) {
      return;
    }
    stance.pulled.put(id, new Pulled(handle, handle.mode()));
    handle.setMode(GolemMode.FOLLOW);
  }

  private void restore(Stance stance, UUID id) {
    Pulled pulled = stance.pulled.remove(id);
    if (pulled != null && pulled.handle().mode() == GolemMode.FOLLOW) {
      pulled.handle().setMode(pulled.before());
    }
  }

  /** Each golem in range holds one brace for the whole stance, turned toward its nearest threat. */
  private void brace(PlayerRef player, Stance stance, MobRef body, long now) {
    Vec3 facing = facing(body);
    boolean healing = body.health() < body.maxHealth();
    Brace brace = stance.braces.get(body.uuid());
    if (brace == null) {
      FxAttach attach = Fx.attachForClients(this, body, new FxCue(GolemancyDeclarations.CUE_BASTION_BRACE,
          FxArgs.builder().number("height", body.height()).vector("facing", facing).flag("healing", healing).build()),
          FxKind.AESTHETIC, player);
      stance.braces.put(body.uuid(), new Brace(attach, now, facing, healing));
      plant(player, body, facing);
      if (healing) {
        repairSound(player, body);
      }
      return;
    }
    int tick = (int) ((now - brace.started) / MILLIS_PER_TICK);
    boolean changed = false;
    if (facing.dot(brace.facing) < 0.995D) {
      brace.from = brace.facing;
      brace.facing = facing;
      brace.turned = tick;
      changed = true;
    }
    if (healing != brace.healing) {
      brace.healing = healing;
      changed = true;
      if (healing) {
        brace.healFrom = tick;
        repairSound(player, body);
      } else {
        brace.healTo = tick;
      }
    }
    if (changed) {
      brace.attach.update(FxArgs.builder().number("height", body.height()).vector("facing", brace.facing).vector("from", brace.from)
          .integer("turned", brace.turned).integer("at", tick).flag("healing", brace.healing).integer("healFrom", brace.healFrom)
          .integer("healTo", brace.healTo).build());
    }
  }

  /** The shield came down: the ring bashes outward when it can, braces end and pulled golems go back to their jobs. */
  private void end(PlayerRef player, int level, Stance stance) {
    List<GolemHandle> ring = level > 0 ? ringed(player, level) : List.of();
    release(player.uuid());
    if (ring.isEmpty() || AdaptApi.clock().millis() < bashReadyAt.getOrDefault(player.uuid(), 0L)) {
      return;
    }
    fire(player, null, player.location(), Mutations.farmed(player, null), new Bash(ring));
  }

  /** The golems in range standing at their formation slot, or within the bash radius of you when they have none. */
  private List<GolemHandle> ringed(PlayerRef player, int level) {
    List<GolemHandle> ring = new ArrayList<>();
    Loc center = player.location();
    for (GolemHandle handle : Golems.near(player, byLevel(getConfig().radiusByLevel, level), (GolemHandle h) -> true)) {
      Loc slot = GolemFormation.slot(handle, center);
      Loc post = slot == null ? center : slot;
      double tolerance = slot == null ? getConfig().bashRadius : getConfig().ringTolerance;
      if (post.sameWorld(handle.entity().location())
          && post.distanceSquared(handle.entity().location()) <= tolerance * tolerance) {
        ring.add(handle);
      }
    }
    return ring;
  }

  /** Every ringed golem bashes: mobs near the owner take the nearest golem's attack once and fly outward. */
  private Outcome bash(PlayerRef owner, int level, List<GolemHandle> ring) {
    long cooldown = byLevel(getConfig().bashCooldownMillisByLevel, level);
    bashReadyAt.put(owner.uuid(), AdaptApi.clock().millis() + cooldown);
    HudStatus.cooldown(owner, this, cooldown);
    double reach = getConfig().bashRadius;
    Loc center = owner.location();
    for (EntityRef near : owner.nearbyEntities(reach, reach, reach)) {
      if (!(near instanceof LivingRef target) || target.uuid().equals(owner.uuid()) || target.isDead() || Golems.of(target).isPresent()
          || target.location().distanceSquared(center) > reach * reach || target.tameOwner() != null) {
        continue;
      }
      boolean player = target instanceof PlayerRef;
      if (!(player || target.has(EntityTrait.ENEMY)) || !canDamageTarget(owner, target)) {
        continue;
      }
      GolemHandle striker = Golems.nearest(ring, target.location());
      if (!player && striker != null) {
        target.damage(striker.entity().attributeValue(Attributes.ATTACK_DAMAGE), striker.entity());
      }
      Vec3 away = target.location().position().subtract(center.position()).withY(0D);
      Vec3 push = away.lengthSquared() < 1.0E-6D ? center.direction().withY(0D) : away.normalize();
      target.setVelocity(target.velocity().multiply(0.25D).add(push.multiply(getConfig().bashKnockbackBlocks / BLOCKS_PER_SPEED).withY(BASH_LIFT)));
    }
    for (GolemHandle handle : ring) {
      MobRef body = handle.entity();
      cue(body.location().add(0D, 0.1D, 0D), new FxCue(GolemancyDeclarations.CUE_BASTION_BASH, FxArgs.builder()
              .vector("direction", body.location().position().subtract(center.position()).withY(0D)).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
              .particle(Particles.POOF, 6, 0D, 0.2D, 0D, 0.4D, 0.05D).sound(SHIELD_BLOCK, 0.7F, 0.9F));
    }
    return Outcome.INSTANT;
  }

  /** Ends every brace {@code owner}'s golems hold and sends pulled golems back to their own modes. */
  private void release(UUID owner) {
    Stance stance = stances.remove(owner);
    if (stance != null) {
      for (Brace brace : stance.braces.values()) {
        brace.attach.end();
      }
      for (UUID id : List.copyOf(stance.pulled.keySet())) {
        restore(stance, id);
      }
    }
  }

  /** The golem digs its feet in as it joins the rally. */
  private void plant(PlayerRef player, MobRef body, Vec3 facing) {
    Loc feet = body.location();
    BlockRef below = feet.world().blockAt(feet.blockX(), (int) Math.floor(feet.y() - 0.1D), feet.blockZ());
    boolean solid = below != null && below.type() != null && !below.type().path().endsWith("air");
    FxArgs.Builder args = FxArgs.builder().vector("facing", facing);
    if (solid) {
      args.id("ground", below.type());
    }
    cue(feet, new FxCue(GolemancyDeclarations.CUE_BASTION_PLANT, args.build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          if (solid) {
            fx.particle(Particles.blockCrack(below.state()), 4, 0D, 0.1D, 0D, 0.3D, 0.05D);
          }
          fx.particle(Particles.WAX_OFF, 2, facing.x() * 0.5D, 0.1D, facing.z() * 0.5D, 0.1D, 0D)
              .chord(SHIELD_BLOCK, 0.4F, 0.8F, GOLEM_STEP, 0.6F, 0.8F);
        });
  }

  private void repairSound(PlayerRef player, MobRef body) {
    Fx.now(this, body, FxPriority.AMBIENT, FxKind.AESTHETIC, player).sound(GOLEM_REPAIR, 0.4F, 1.2F);
  }

  /** Flat unit facing from {@code body} toward its nearest hostile within 8 blocks, else its own facing. */
  private static Vec3 facing(MobRef body) {
    Vec3 from = body.location().position();
    Vec3 best = null;
    double bestDistance = THREAT_REACH * THREAT_REACH;
    for (EntityRef near : body.nearbyEntities(THREAT_REACH, THREAT_REACH, THREAT_REACH)) {
      if (!(near instanceof LivingRef living) || near instanceof PlayerRef || living.isDead() || !living.has(EntityTrait.ENEMY)
          || living.tameOwner() != null) {
        continue;
      }
      Vec3 toward = near.location().position().subtract(from);
      Vec3 flat = new Vec3(toward.x(), 0D, toward.z());
      double distance = flat.lengthSquared();
      if (distance > 1.0E-4D && distance < bestDistance) {
        bestDistance = distance;
        best = flat.normalize();
      }
    }
    if (best != null) {
      return best;
    }
    Vec3 look = body.location().direction();
    Vec3 flat = new Vec3(look.x(), 0D, look.z());
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
  }

  /** Whether {@code body} is a golem of a player holding the stance within rally range; null otherwise. */
  private @Nullable PlayerRef rallied(EntityRef body) {
    if (!(body instanceof MobRef mob)) {
      return null;
    }
    PlayerRef owner = Golems.of(mob).map(Golems::owner).orElse(null);
    if (owner == null || !holding(owner)) {
      return null;
    }
    int level = getActiveLevel(owner);
    double reach = byLevel(getConfig().radiusByLevel, Math.max(1, level));
    boolean near = owner.location().sameWorld(mob.location()) && owner.location().distanceSquared(mob.location()) <= reach * reach;
    return level > 0 && near ? owner : null;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled()) {
      return;
    }
    PlayerRef owner = rallied(e.entity());
    if (owner != null) {
      e.setDamage(e.damage() * (1D - byLevel(getConfig().reductionByLevel, getActiveLevel(owner))));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    if (!e.isCancelled() && rallied(e.entity()) != null) {
      e.setKnockback(Vec3.ZERO);
    }
  }

  /** Players that draw no cues see two glow motes rise along a golem as it heals; cue viewers have the brace's light. */
  private void healAccent(PlayerRef owner, MobRef body) {
    Loc at = body.location();
    double reach = FALLBACK_REACH * FALLBACK_REACH;
    for (PlayerRef viewer : body.world().players()) {
      if (viewer.location().distanceSquared(at) <= reach && DisplayRig.fallbackViewer(viewer)) {
        Fx.now(this, body, FxPriority.AMBIENT, FxKind.AESTHETIC, owner).only(viewer)
            .particle(Particles.GLOW, 2, 0D, body.height() * 0.5D, 0D, 0.2D, 0.02D);
      }
    }
  }

  /** One golem's brace: its attach and the ticks, counted from the attach, at which its facing and healing changed. */
  private static final class Brace {
    private final FxAttach attach;
    private final long started;
    private Vec3 facing;
    private Vec3 from;
    private int turned;
    private boolean healing;
    private int healFrom;
    private int healTo = -1;

    private Brace(FxAttach attach, long started, Vec3 facing, boolean healing) {
      this.attach = attach;
      this.started = started;
      this.facing = facing;
      this.from = facing;
      this.healing = healing;
    }
  }

  /** One owner's running stance: braces, pulled golems and the time of the last pulse. */
  private static final class Stance {
    private final Map<UUID, Brace> braces = new ConcurrentHashMap<>();
    private final Map<UUID, Pulled> pulled = new ConcurrentHashMap<>();
    private long lastPulse = AdaptApi.clock().millis();
  }

  private record Pulled(GolemHandle handle, GolemMode before) {
  }

  private record Start(List<GolemHandle> golems) {
  }

  private record Bash(List<GolemHandle> ring) {
  }

  /** Bastion Stance as its own check reads it: level, sneak preference, raised shield or sneak stance, held shield. */
  private boolean holding(PlayerRef player) {
    BlockingBastionStance stance = PairAbility.owned(BlockingBastionStance.ID, BlockingBastionStance.class);
    return stance != null && stance.holds(player, Golems.level(BlockingBastionStance.ID, player));
  }

  @ConfigDescription("While you hold Bastion Stance your golems ring you, take less damage, heal and ignore knockback; lowering the shield bashes the ring outward.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which golems rally at levels 1, 2 and 3.", impact = "Higher values rally golems from farther away.")
    double[] radiusByLevel = {24D, 32D, 48D};
    @ConfigDoc(value = "Share of damage rallied golems ignore at levels 1, 2 and 3.", impact = "Higher values make the ring harder to break.")
    double[] reductionByLevel = {0.4D, 0.55D, 0.7D};
    @ConfigDoc(value = "Health each rallied golem heals per second at levels 1, 2 and 3.", impact = "Higher values heal golems faster.")
    double[] regenByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Blocks from its formation slot within which a golem counts as in the ring and bashes.", impact = "Higher values let golems still on their way bash.")
    double ringTolerance = 3D;
    @ConfigDoc(value = "Blocks from you within which the outward bash hits.", impact = "Higher values bash mobs from farther away.")
    double bashRadius = 6D;
    @ConfigDoc(value = "Blocks the outward bash throws what it hits.", impact = "Higher values throw mobs farther.")
    double bashKnockbackBlocks = 5D;
    @ConfigDoc(value = "Milliseconds before the outward bash can happen again at levels 1, 2 and 3.", impact = "Lower values allow more frequent bashes.")
    long[] bashCooldownMillisByLevel = {30_000L, 25_000L, 20_000L};
  }
}
