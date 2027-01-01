package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Herbalism, second ability: with Brickbat, a thrown sweet berry holds the creature it hits and the
 * hostiles around it in a bramble. Players hit are slowed, never held; bosses are slowed only.
 */
public final class BrambleThrow extends PairAbility<BrambleThrow.Config> {
  private static final DataKey<String> BRAMBLE = DataKey.adapt("bramble-throw", DataCodecs.STRING);
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id BERRIES = Id.minecraft("sweet_berries");
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id AIR = Id.minecraft("air");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Map<UUID, Long> immuneUntil = new ConcurrentHashMap<>();

  public BrambleThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
    requires(ArchitectBrickbat.ID);
  }

  @Override
  public void unregister() {
    immuneUntil.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().areaByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().perEntityImmunityMillis, 0), 3);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    if (e.action() != InteractAction.LEFT_CLICK_AIR || (e.hand() != null && e.hand() != Hand.MAIN_HAND) || hand == null
        || !BERRIES.equals(hand.type()) || getActiveLevel(player) <= 0) {
      return;
    }
    ArchitectBrickbat brickbat = owned(ArchitectBrickbat.ID, ArchitectBrickbat.class);
    if (brickbat != null && brickbat.getActiveLevel(player) > 0) {
      fire(player, null, player.eyeLocation(), false);
    }
  }

  /** A thrown bush is planted grown; while it holds, picking or bone-mealing it is refused so it never yields berries. */
  @Handle(priority = EventPriority.HIGHEST)
  public void onHeldBush(PlayerInteractEvent e) {
    BlockRef block = e.clickedBlock();
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && block != null && BUSH.equals(block.type())
        && TemporaryBlocks.isHeld(block)) {
      e.setUseBlock(UseResult.DENY);
      e.setUseItem(UseResult.DENY);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef ball = e.projectile();
    if (ball == null || ball.data() == null || !ball.data().has(BRAMBLE) || !(ball.shooter() instanceof PlayerRef player)) {
      return;
    }
    ball.remove();
    if (e.hitEntity() instanceof LivingRef target && getActiveLevel(player) > 0) {
      snare(player, target);
    }
  }

  /** Holds the creature hit and the hostiles within the level's area of it, once each per immunity window. */
  private void snare(PlayerRef player, LivingRef hit) {
    int level = getActiveLevel(player);
    long now = AdaptApi.clock().millis();
    immuneUntil.values().removeIf((Long until) -> until <= now);
    int ticks = Math.max(1, (int) (byLevel(getConfig().holdMillisByLevel, level) / 50L));
    List<LivingRef> held = new ArrayList<>();
    int slowed = catchOne(player, hit, ticks, now, held);
    double area = byLevel(getConfig().areaByLevel, level);
    if (area > 0D) {
      Loc center = hit.location();
      for (EntityRef entity : center.world().nearbyEntities(center.position(), area, area, area)) {
        if (entity instanceof LivingRef living && !living.uuid().equals(hit.uuid()) && !living.uuid().equals(player.uuid())
            && !living.isDead() && hostile(living) && living.location().position().distance(center.position()) <= area) {
          slowed += catchOne(player, living, ticks, now, held);
        }
      }
    }
    if (held.isEmpty() && slowed == 0) {
      return;
    }
    for (LivingRef creature : held) {
      plant(player, creature, ticks);
    }
    addStat(player, "architect.bramble-throw.held", held.size());
    Loc at = hit.location();
    cue(at.add(0D, 0.2D, 0D), new FxCue(ArchitectDeclarations.Cues.BRAMBLE, FxArgs.builder()
            .number("radius", Math.max(1D, area + 0.7D)).integer("count", held.size() + slowed).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .ring(Particles.HAPPY_VILLAGER, Math.max(1D, area + 0.7D), 12, 0.05D)
            .sound(Sounds.BLOCK_SWEET_BERRY_BUSH_PICK_BERRIES, 0.8F, 0.8F));
  }

  /** Holds one creature when it may be held (added to {@code held}), or slows it; 1 when it was slowed, else 0. */
  private int catchOne(PlayerRef player, LivingRef target, int ticks, long now, List<LivingRef> held) {
    if (!canDamageTarget(player, target) || isProtectedFriendly(player, target)) {
      return 0;
    }
    if (target instanceof PlayerRef other) {
      if (TargetRules.isAlly(player, other)) {
        return 0;
      }
      slow(other);
      return 1;
    }
    if (TargetRules.isBoss(target)) {
      slow(target);
      return 1;
    }
    if (immuneUntil.getOrDefault(target.uuid(), 0L) > now || !Roots.apply(this, target, ticks, player, 0D)) {
      return 0;
    }
    immuneUntil.put(target.uuid(), now + getConfig().perEntityImmunityMillis);
    held.add(target);
    return 0;
  }

  private void slow(LivingRef target) {
    target.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, getConfig().playerSlowAmplifier));
  }

  private static boolean hostile(LivingRef living) {
    return living.has(EntityTrait.ENEMY) || living.has(EntityTrait.MONSTER);
  }

  /** A grown bush at the held creature's feet for as long as it holds; it cannot be picked. */
  private void plant(PlayerRef player, LivingRef target, int ticks) {
    BlockRef feet = target.world().blockAt(target.location());
    if (!feet.isAir() || !canBlockPlace(player, feet.location()) || !ProtectionProbes.attemptBlockPlaceProbe(player, feet)) {
      return;
    }
    feet.setType(BUSH, true);
    TemporaryBlocks.hold(feet);
    BlockStateRef grown = feet.state();
    int stages = Math.max(1, grown.maxAge());
    feet.setState(grown.with("age", Integer.toString(stages)), true);
    AdaptApi.scheduler().runAt(feet.location(), () -> {
      TemporaryBlocks.release(feet);
      if (BUSH.equals(feet.type())) {
        feet.setType(AIR, true);
      }
    }, ticks);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef hand = player.inventory().mainHand();
    if (hand == null || hand.isEmpty()) {
      return Outcome.MISSED;
    }
    Loc eye = player.eyeLocation();
    Vec3 velocity = eye.direction().normalize().multiply(getConfig().throwSpeed);
    ItemRef shown = hand.copyWithAmount(1);
    if (ThrownPort.current().available() && throwModded(player, eye, velocity)) {
      hand.setAmount(hand.amount() - 1);
      player.inventory().setMainHand(hand);
      fx(eye, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_SNOWBALL_THROW, 0.7F, 0.8F);
      HudStatus.cooldown(player, this, cooldownMillis(use.level()));
      return Outcome.INSTANT;
    }
    ProjectileRef ball = player.launchProjectile(SNOWBALL, (ProjectileRef thrown) -> {
      thrown.setItem(shown);
      thrown.setVelocity(velocity);
      thrown.data().set(BRAMBLE, BERRIES.path());
    });
    if (ball == null) {
      return Outcome.MISSED;
    }
    hand.setAmount(hand.amount() - 1);
    player.inventory().setMainHand(hand);
    fx(eye, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_SNOWBALL_THROW, 0.7F, 0.8F);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.INSTANT;
  }

  /** Throws the bush as a tumbling block that snares what it strikes. */
  private boolean throwModded(PlayerRef player, Loc eye, Vec3 velocity) {
    BlockStateRef state = AdaptApi.platform().host().items().blockState(BUSH);
    if (state == null) {
      return false;
    }
    return ThrownPort.current().throwBlock(player, state, eye, velocity, ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK)
        .spin(14D)
        .lifetimeTicks(60)
        .onHit((ThrownHit hit) -> {
          if (hit.entity() instanceof LivingRef target && getActiveLevel(player) > 0) {
            snare(player, target);
          }
        })
        .build()).isPresent();
  }

  @ConfigDescription("Brickbat throws sweet berries that hold the creature hit and the hostiles beside it in a bramble.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the bramble holds at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold targets longer.")
    long[] holdMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Blocks around the creature hit within which hostiles are also held, at levels 1, 2 and 3.", impact = "Higher values catch more of a pack.")
    int[] areaByLevel = {0, 1, 2};
    @ConfigDoc(value = "Milliseconds a creature, once held, cannot be held again.", impact = "Higher values stop a mob from being held back to back.")
    long perEntityImmunityMillis = 8_000L;
    @ConfigDoc(value = "Ticks a player or boss hit is slowed instead of held.", impact = "Higher values slow them longer.")
    int playerSlowTicks = 30;
    @ConfigDoc(value = "Slowness amplifier for a player or boss hit; 1 is Slowness II.", impact = "Higher values slow them harder.")
    int playerSlowAmplifier = 1;
    @ConfigDoc(value = "Throw speed in blocks per tick.", impact = "Higher values throw flatter and farther.")
    double throwSpeed = 1.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 2_500L, 2_000L};
    }
  }
}
