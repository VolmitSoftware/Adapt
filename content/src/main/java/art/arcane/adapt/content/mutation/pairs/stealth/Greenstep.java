package art.arcane.adapt.content.mutation.pairs.stealth;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthExecution;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Stealth leading Herbalism, second ability: with no decoy standing, the Decoy Swap key steps you into any grass, crop,
 * flower or leaf cover you can see. You arrive veiled, every mob at the spot you left loses you, and your first hit on a
 * creature that cannot see you is a Death Mark opening.
 */
public final class Greenstep extends PairAbility<Greenstep.Config> {
  static final Id CUE = StealthDeclarations.cue("greenstep");
  static final int PHASE_LEAVE = 0;
  static final int PHASE_ARRIVE = 1;
  private static final int HEADROOM = 2;
  private static final double BODY_HEIGHT = 0.9D;

  private final Map<UUID, Long> openings = playerState();
  private Subscription key = Subscription.NONE;

  public Greenstep(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fern"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.f(byLevel(c.rangeByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
    statLore(v, Format.duration(c.veilTicks * 50L, 0), 3);
    statLore(v, Format.duration(c.openingWindowMillis, 0), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    key = BindingRoute.on(this, StealthDeclarations.DECOY_SWAP, this::pressed);
  }

  @Override
  public void unregister() {
    key.cancel();
    openings.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Sneak and swap hands; the swap stays cancelled only when the step happens. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (player.isSneaking() && BindingRoute.vanilla(player, StealthDeclarations.DECOY_SWAP) && pressed(player)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    openings.remove(e.player().uuid());
  }

  /** A standing decoy keeps the press for Decoy Swap. */
  private boolean pressed(PlayerRef player) {
    return getActiveLevel(player) > 0 && StealthKit.decoy(player) == null && readyToFire(player)
        && fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Config c = getConfig();
    Loc from = player.location();
    Loc to = destination(player, byLevel(c.rangeByLevel, use.level()));
    if (to == null || !SafeTeleport.admits(this, player, player, to)) {
      return Outcome.MISSED;
    }
    StealthSmoke.shakeOff(player, c.loseRange);
    cue(from, PHASE_LEAVE, player);
    if (!SafeTeleport.moveEntity(this, player, player, to)) {
      return Outcome.MISSED;
    }
    StealthVeil.apply(player, c.veilTicks, 0);
    openings.put(player.uuid(), AdaptApi.clock().millis() + c.openingWindowMillis);
    cue(to, PHASE_ARRIVE, player);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    addStat(player, "stealth.greenstep.steps", 1);
    return Outcome.QUIET;
  }

  /** Your first hit within the window on a creature that cannot see you becomes a Death Mark opening. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    Long until = openings.get(player.uuid());
    if (until == null) {
      return;
    }
    LivingRef target = combat.target();
    if (AdaptApi.clock().millis() > until) {
      openings.remove(player.uuid(), until);
      return;
    }
    if (!(target instanceof MobRef) || !StealthExecution.isExecutable(player, target)
        || !StealthKit.unseenBy(player, target) || !openings.remove(player.uuid(), until)) {
      return;
    }
    DeathMark mark = StealthKit.enabled(DeathMark.ID, DeathMark.class);
    if (mark != null && mark.getActiveLevel(player) > 0) {
      mark.open(player, target, getConfig().openingWindowMillis);
    }
  }

  /**
   * The spot in plant cover the player looks at within {@code range}: walked along the view in quarter steps, so grass
   * and crops the view passes through do not block it and leaves or any other solid block do. Null when the view ends
   * on nothing a player can stand in.
   */
  private @Nullable Loc destination(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    Vec3 origin = eye.position();
    Vec3 look = eye.direction().normalize();
    double step = getConfig().sampleStep;
    BlockRef previous = null;
    BlockRef last = null;
    for (double along = getConfig().minDistance; along <= range; along += step) {
      Vec3 point = origin.add(look.multiply(along));
      BlockRef cell = player.world().blockAt((int) Math.floor(point.x()), (int) Math.floor(point.y()),
          (int) Math.floor(point.z()));
      if (last != null && last.pos().equals(cell.pos())) {
        continue;
      }
      last = cell;
      if (PlantCover.leaves(cell.type())) {
        return standing(player, previous, cell.relative(0, 1, 0));
      }
      if (PlantCover.plant(cell.type())) {
        BlockRef below = cell.relative(0, -1, 0);
        BlockRef feet = below.type().equals(cell.type()) ? below : cell;
        Loc spot = standing(player, feet);
        if (spot != null) {
          return spot;
        }
        previous = cell;
        continue;
      }
      if (open(cell)) {
        previous = cell;
        continue;
      }
      BlockRef above = cell.relative(0, 1, 0);
      return PlantCover.plant(above.type()) ? standing(player, above) : null;
    }
    return null;
  }

  /** The first of {@code feet} that can be stood in: open with headroom above and something solid beneath. */
  private @Nullable Loc standing(PlayerRef player, @Nullable BlockRef... candidates) {
    for (BlockRef feet : candidates) {
      if (feet == null || !open(feet)) {
        continue;
      }
      BlockRef below = feet.relative(0, -1, 0);
      if (open(below) || below.isLiquid()) {
        continue;
      }
      boolean headroom = true;
      for (int up = 1; up < HEADROOM; up++) {
        headroom &= open(feet.relative(0, up, 0));
      }
      if (headroom) {
        Loc aim = player.location();
        return new Loc(feet.world(), feet.x() + 0.5D, feet.y(), feet.z() + 0.5D, aim.yaw(), aim.pitch());
      }
    }
    return null;
  }

  /** Air or a plant a body passes through. */
  private static boolean open(BlockRef block) {
    return block.isAir() || block.isPassable() || (PlantCover.plant(block.type()) && !PlantCover.leaves(block.type()));
  }

  private void cue(Loc at, int phase, PlayerRef player) {
    FxArgs args = FxArgs.builder().integer("phase", phase).build();
    cue(at.add(0D, BODY_HEIGHT, 0D), new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.particle(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.8F), 8, 0D, 0D, 0D, 0.4D, 0D);
          fx.particle(Particles.HAPPY_VILLAGER, 3, 0D, 0.1D, 0D, 0.3D, 0D);
          fx.sound(phase == PHASE_ARRIVE ? Sounds.BLOCK_AZALEA_LEAVES_PLACE : Sounds.BLOCK_AZALEA_LEAVES_BREAK,
              0.6F, phase == PHASE_ARRIVE ? 1.1F : 0.9F);
        });
  }

  @ConfigDescription("With no decoy standing, the swap key steps you into plant cover you can see, hidden.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far away the plant cover may be at levels 1, 2 and 3, in blocks.", impact = "Higher values let you step across wider ground.")
    double[] rangeByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "How long you stay veiled after arriving, in ticks.", impact = "Higher values keep you hidden longer after the step.")
    int veilTicks = 60;
    @ConfigDoc(value = "Radius around where you left within which mobs lose you as a target, in blocks.", impact = "Higher values drop hunters from farther away.")
    double loseRange = 16D;
    @ConfigDoc(value = "How long after arriving the first hit on an unaware creature is a Death Mark opening, in milliseconds.", impact = "Higher values give more time to strike.")
    long openingWindowMillis = 2_000L;
    @ConfigDoc(value = "Spacing of the samples along your view when looking for cover, in blocks.", impact = "Lower values never skip a thin plant but cost more per press.")
    double sampleStep = 0.25D;
    @ConfigDoc(value = "How far in front of your eyes the search for cover starts, in blocks.", impact = "Higher values ignore cover right at your feet.")
    double minDistance = 0.75D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
