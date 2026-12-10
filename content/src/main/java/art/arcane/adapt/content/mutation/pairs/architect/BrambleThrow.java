package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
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

/**
 * Architect leading Herbalism, second ability: with Brickbat, sweet berries and cobwebs can be thrown. The throw plants
 * a berry bush or a cobweb at the creature's feet, holding it in place, and the plant is gone afterwards.
 */
public final class BrambleThrow extends PairAbility<BrambleThrow.Config> {
  private static final DataKey<String> BRAMBLE = DataKey.adapt("bramble-throw", DataCodecs.STRING);
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id BERRIES = Id.minecraft("sweet_berries");
  private static final Id COBWEB = Id.minecraft("cobweb");
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id AIR = Id.minecraft("air");

  public BrambleThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
    requires(ArchitectBrickbat.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    if (e.action() != InteractAction.LEFT_CLICK_AIR || (e.hand() != null && e.hand() != Hand.MAIN_HAND) || hand == null
        || (!BERRIES.equals(hand.type()) && !COBWEB.equals(hand.type())) || getActiveLevel(player) <= 0) {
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
    Id plant = Id.minecraft(ball.data().get(BRAMBLE));
    ball.remove();
    if (e.hitEntity() instanceof LivingRef target && getActiveLevel(player) > 0) {
      plant(player, target, plant);
    }
  }

  private void plant(PlayerRef player, LivingRef target, Id plant) {
    BlockRef feet = target.world().blockAt(target.location());
    if (!feet.isAir() || !canBlockPlace(player, feet.location()) || !ProtectionProbes.attemptBlockPlaceProbe(player, feet)) {
      return;
    }
    boolean web = COBWEB.equals(plant);
    feet.setType(web ? COBWEB : BUSH, true);
    TemporaryBlocks.hold(feet);
    target.setVelocity(new Vec3(0D, 0D, 0D));
    int ticks = Math.max(1, (int) (byLevel(getConfig().holdMillisByLevel, getActiveLevel(player)) / 50L));
    Id placed = feet.type();
    if (!web && ArchitectDeclarations.registered()) {
      BlockStateRef grown = feet.state();
      int stages = Math.max(1, grown.maxAge());
      feet.setState(grown.with("age", Integer.toString(stages)), true);
      for (int stage = 1; stage <= stages; stage++) {
        int age = stages - stage;
        AdaptApi.scheduler().runAt(feet.location(), () -> {
          if (placed.equals(feet.type())) {
            feet.setState(feet.state().with("age", Integer.toString(age)), true);
            cue(feet.center(), FxCue.of(ArchitectDeclarations.Cues.BRAMBLE), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
                player, (FxEmitter fallback) -> {
                });
          }
        }, Math.max(1, ticks * stage / (stages + 1)));
      }
    }
    AdaptApi.scheduler().runAt(feet.location(), () -> {
      TemporaryBlocks.release(feet);
      if (placed.equals(feet.type())) {
        feet.setType(AIR, true);
      }
    }, ticks);
    fx(feet.center(), FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_SWEET_BERRY_BUSH_PICK_BERRIES, 0.8F, 0.8F);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef hand = player.inventory().mainHand();
    if (hand == null || hand.isEmpty()) {
      return Outcome.MISSED;
    }
    String plant = hand.type().path();
    Loc eye = player.eyeLocation();
    Vec3 velocity = eye.direction().normalize().multiply(getConfig().throwSpeed);
    ItemRef shown = hand.copyWithAmount(1);
    if (ThrownPort.current().available() && throwModded(player, eye, velocity, hand.type())) {
      hand.setAmount(hand.amount() - 1);
      player.inventory().setMainHand(hand);
      fx(eye, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_SNOWBALL_THROW, 0.7F, 0.8F);
      return Outcome.INSTANT;
    }
    ProjectileRef ball = player.launchProjectile(SNOWBALL, (ProjectileRef thrown) -> {
      thrown.setItem(shown);
      thrown.setVelocity(velocity);
      thrown.data().set(BRAMBLE, plant);
    });
    if (ball == null) {
      return Outcome.MISSED;
    }
    hand.setAmount(hand.amount() - 1);
    player.inventory().setMainHand(hand);
    fx(eye, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_SNOWBALL_THROW, 0.7F, 0.8F);
    return Outcome.INSTANT;
  }

  /** Throws the bush or web as a tumbling block that plants itself at the feet of what it strikes. */
  private boolean throwModded(PlayerRef player, Loc eye, Vec3 velocity, Id held) {
    Id plant = COBWEB.equals(held) ? COBWEB : BUSH;
    BlockStateRef state = AdaptApi.platform().host().items().blockState(plant);
    if (state == null) {
      return false;
    }
    return ThrownPort.current().throwBlock(player, state, eye, velocity, ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK)
        .spin(14D)
        .lifetimeTicks(60)
        .onHit((ThrownHit hit) -> {
          if (hit.entity() instanceof LivingRef target && getActiveLevel(player) > 0) {
            plant(player, target, COBWEB.equals(plant) ? COBWEB : BERRIES);
          }
        })
        .build()).isPresent();
  }

  @ConfigDescription("Brickbat throws sweet berries and cobwebs that root their target in place.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the planted bush or web holds at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold targets longer.")
    long[] holdMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Throw speed in blocks per tick.", impact = "Higher values throw flatter and farther.")
    double throwSpeed = 1.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 2_500L, 2_000L};
    }
  }
}
