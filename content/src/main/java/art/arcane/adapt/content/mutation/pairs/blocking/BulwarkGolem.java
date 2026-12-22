package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.golem.GolemCombat;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * Blocking leading Golemancy, second ability: swap hands with the shield raised and an iron golem bound to you stands up
 * beside you for half a minute. Mobs whose hits your shield blocks turn on it, and it counts as your golem for every
 * Golemancy and pair effect while it stands.
 */
public final class BulwarkGolem extends ShieldAbility<BulwarkGolem.Config> {
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final Id IRON_BLOCK = Id.minecraft("iron_block");
  private static final int[] SPOT_RISE = {0, 1, -1, -2};

  private final Subscription ends;

  public BulwarkGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"), Hook.BLOCK, Hook.PARRY);
    ends = GolemancyRuntime.onUnbind(this::ended);
  }

  @Override
  public void unregister() {
    ends.cancel();
    super.unregister();
  }

  /** Whether a golem fights: not a copper golem, and not one with combat switched off. */
  static boolean combatant(GolemHandle golem) {
    return golem.body().fights() && GolemCombat.enabled(golem);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lifetimeTicksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  /** The swap key with the shield raised calls the golem; the swap itself never happens. */
  @Handle(priority = EventPriority.HIGH)
  public void swap(PlayerSwapHandItemsEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || getActiveLevel(p) <= 0 || !usable() || !p.isBlocking() || !BlockingShields.held(this, p)) {
      return;
    }
    e.setCancelled(true);
    if (readyToFire(p)) {
      fire(p, null, p.location(), false, e);
    }
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    handOff(defender, attacker);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    handOff(defender, attacker);
  }

  /** The mob whose hit the shield took turns on the golem; the tether flickers from the shield on each change. */
  private void handOff(PlayerRef defender, @Nullable LivingRef attacker) {
    if (!(attacker instanceof MobRef mob) || !mob.isValid() || mob.isDead()) {
      return;
    }
    GolemHandle golem = standing(defender);
    MobRef body = golem == null ? null : golem.entity();
    if (body == null || !body.isValid() || body.uuid().equals(mob.uuid())
        || (mob.target() != null && mob.target().uuid().equals(body.uuid()))) {
      return;
    }
    mob.setTarget(body);
    GuardFx.tether(this, defender, body, BlockingDeclarations.CUE_INTERPOSE, null, defender, (FxEmitter fallback) -> {
      Vec3 to = body.location().position().add(0D, body.height() * 0.6D, 0D).subtract(defender.eyeLocation().position());
      fallback.line(Particles.CRIT, to.x(), to.y(), to.z(), getConfig().tetherPoints);
    });
  }

  /** The player's summoned golem, or null when none stands. */
  @Nullable GolemHandle standing(PlayerRef owner) {
    return OwnedGolems.nearest(owner, owner.location(), getConfig().findRange, GolemHandle::summoned);
  }

  /** A summoned golem hurts a player only where the owner may, and for a share of the blow. */
  @Handle(priority = EventPriority.HIGH)
  public void share(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef victim) || !(e.damager() instanceof MobRef golem)) {
      return;
    }
    Optional<GolemHandle> bound = GolemancyRuntime.handle(golem);
    if (bound.isEmpty() || !bound.get().summoned()) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(bound.get().owner());
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    if (!canDamageTarget(owner, victim)) {
      e.setCancelled(true);
      return;
    }
    e.setDamage(e.damage() * getConfig().playerDamageShare);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    int level = use.level();
    Config c = getConfig();
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    Loc spot = registry.isPresent() ? spot(p) : null;
    if (spot == null) {
      return Outcome.MISSED;
    }
    MobRef body = spawn(p, spot);
    if (body == null) {
      return Outcome.MISSED;
    }
    try {
      registry.get().bindSummoned(p, body, (int) byLevel(c.lifetimeTicksByLevel, level));
    } catch (IllegalStateException refused) {
      body.remove();
      return Outcome.MISSED;
    }
    GuardFx.cue(this, spot, BlockingDeclarations.CUE_BULWARK_GOLEM, FxArgs.builder().number("tall", body.height()).build(),
        FxPriority.COMBAT, p, (FxEmitter fallback) -> fallback
            .particle(GuardFx.crack(IRON_BLOCK), c.assembleChips, 0D, 0.3D, 0D, 0.5D, 0.1D)
            .chord(Sounds.BLOCK_ANVIL_PLACE, 0.6F, 0.6F, Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.8F, 1.0F));
    HudStatus.cooldown(p, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  private @Nullable MobRef spawn(PlayerRef owner, Loc at) {
    MobRef[] raised = new MobRef[1];
    EntityRef spawned = at.world().spawn(IRON_GOLEM, at, (EntityRef entity) -> {
      if (entity instanceof MobRef golem) {
        golem.setPersistent(false);
        golem.setRemoveWhenFarAway(false);
        golem.setCanPickupItems(false);
        golem.setPlayerCreated(true);
        raised[0] = golem;
      }
    });
    if (raised[0] == null || spawned == null || !spawned.isValid()) {
      if (spawned != null && spawned.isValid()) {
        spawned.remove();
      }
      return null;
    }
    return raised[0];
  }

  /** The spot ahead of the player with room and floor for the golem that claims and the border let the player stand at. */
  private @Nullable Loc spot(PlayerRef p) {
    Config c = getConfig();
    Loc origin = p.location();
    Vec3 dir = GuardFx.level(p);
    double x = origin.x() + (dir.x() * c.spawnAhead);
    double z = origin.z() + (dir.z() * c.spawnAhead);
    for (int rise : SPOT_RISE) {
      Loc at = new Loc(origin.world(), x, Math.floor(origin.y()) + rise, z, origin.yaw(), 0F);
      BlockRef floor = origin.world().blockAt((int) Math.floor(x), (int) at.y() - 1, (int) Math.floor(z));
      if (floor.isSolid() && !floor.isLiquid() && roomFor(at)) {
        Loc admitted = canBlockPlace(p, at) ? RiftBlink.admitPredicted(this, p, origin, at) : null;
        if (admitted != null) {
          return admitted.withRotation(origin.yaw(), 0F);
        }
        return null;
      }
    }
    return null;
  }

  private boolean roomFor(Loc at) {
    double half = getConfig().golemWidth * 0.5D;
    double height = getConfig().golemHeight;
    return RiftBlinkPath.isSafeDestination(at, height)
        && RiftBlinkPath.isSafeDestination(at.add(half, 0D, half), height)
        && RiftBlinkPath.isSafeDestination(at.add(-half, 0D, half), height)
        && RiftBlinkPath.isSafeDestination(at.add(half, 0D, -half), height)
        && RiftBlinkPath.isSafeDestination(at.add(-half, 0D, -half), height);
  }

  /** The golem is gone, by timer, death, distance or its owner leaving: it crumbles where it stood. */
  private void ended(UUID owner, GolemHandle golem) {
    MobRef body = golem.summoned() ? golem.entity() : null;
    PlayerRef player = body == null ? null : AdaptApi.platform().host().player(owner);
    if (player == null || getLevel(player) <= 0 || !body.isValid()) {
      return;
    }
    GuardFx.cue(this, body.location(), BlockingDeclarations.CUE_BULWARK_FADE, FxArgs.builder().number("tall", body.height()).build(),
        FxPriority.COMBAT, player, (FxEmitter fallback) -> fallback
            .particle(GuardFx.crack(IRON_BLOCK), getConfig().crumbleChips, 0D, 1D, 0D, 0.6D, 0.05D)
            .sound(Sounds.ENTITY_IRON_GOLEM_DEATH, 0.4F, 1.4F));
  }

  @ConfigDescription("Swap hands with the shield raised to call an iron golem bound to you. Mobs whose hits your shield blocks turn on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the golem stands at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the golem for longer.")
    int[] lifetimeTicksByLevel = {600, 700, 800};
    @ConfigDoc(value = "Blocks in front of you the golem stands up.", impact = "Higher values raise it farther from you.")
    double spawnAhead = 2D;
    @ConfigDoc(value = "Height of the room the golem needs, in blocks.", impact = "Higher values refuse low ceilings.")
    double golemHeight = 2.7D;
    @ConfigDoc(value = "Width of the room the golem needs, in blocks.", impact = "Higher values refuse tight spots.")
    double golemWidth = 1.4D;
    @ConfigDoc(value = "Blocks from you to look for your standing golem when a mob hands off.", impact = "Higher values find the golem farther away.")
    double findRange = 32D;
    @ConfigDoc(value = "Share of its damage the golem does to players, where harming them is allowed.", impact = "Higher values make it hit players harder.")
    double playerDamageShare = 0.5D;
    @ConfigDoc(value = "Metal chips thrown by plain clients when the golem forms.", impact = "Higher values draw more chips.")
    int assembleChips = 12;
    @ConfigDoc(value = "Metal chips thrown by plain clients when the golem crumbles.", impact = "Higher values draw more chips.")
    int crumbleChips = 14;
    @ConfigDoc(value = "Points of the tether line plain clients see when a mob hands off.", impact = "Higher values draw a denser line.")
    int tetherPoints = 6;

    public Config() {
      cooldownMillisByLevel = new long[]{90_000L, 80_000L, 70_000L};
    }
  }
}
