package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.adaptation.brewing.BrewResults;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.ranged.HeartseekerGuidance;
import art.arcane.adapt.content.adaptation.ranged.RangedHeartseeker;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BrewingStandRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Ranged, second ability: a spider eye brews a Night Vision potion into an Eagle Draught. While it
 * runs, each shot you loose marks where it will land, and drawing a bow spots a target at twice Heartseeker's lock
 * range by making it glow.
 */
public final class EagleDraught extends PairAbility<EagleDraught.Config> {
  static final DataKey<Byte> EAGLE = DataKey.adapt("eagle_draught", DataCodecs.BYTE);
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");
  private static final Id GLOWING = Id.minecraft("glowing");
  private static final Rgb RETICLE = Rgb.of(0xFFD34A);
  private static final double GRAVITY = 0.05D;
  private static final double DRAG = 0.99D;
  private static final int MAX_STEPS = 120;
  private final BrewingRecipe recipe;
  private final Map<UUID, Long> until = new ConcurrentHashMap<>();

  public EagleDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
    ItemRef draught = BrewResults.result(AdaptIds.Potions.EAGLE_DRAUGHT, () -> Potions.of(Potions.Type.REGULAR)
        .setName(Text.key(PairMessages.signatureKey(slot) + ".name").resolve()).setColor(Rgb.of(0xC9A227))
        .addEffect(EffectInstance.of(NIGHT_VISION, 3600, 0)).build());
    draught.data().set(EAGLE, (byte) 1);
    recipe = new BrewingRecipe(Id.adapt("brewing-eagle-draught"), Id.minecraft("spider_eye"),
        Potions.vanilla(Potions.Type.REGULAR, NIGHT_VISION), draught, 400, 20);
    registerBrewingRecipe(recipe);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().draughtMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(AdaptBrewCompleteEvent e) {
    PlayerRef brewer = StandBrews.recipe(this, e) == null ? null : StandBrews.brewer(e);
    Optional<BrewingStandRef> stand = StandBrews.stand(e);
    if (brewer == null || stand.isEmpty() || getActiveLevel(brewer) <= 0) {
      return;
    }
    int ticks = (int) (byLevel(getConfig().draughtMillisByLevel, getActiveLevel(brewer)) / 50L);
    for (int slot : StandBrews.filled(stand.get(), recipe)) {
      ItemRef bottle = stand.get().bottle(slot);
      bottle.potionContents().ifPresent((PotionContents contents) -> bottle.setPotionContents(
          contents.withCustomEffects(List.of(EffectInstance.of(NIGHT_VISION, ticks, 0)))));
      stand.get().setBottle(slot, bottle);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    if (!e.isCancelled() && e.item().data().has(EAGLE) && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, e.player().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player) || !active(player) || e.projectile() == null) {
      return;
    }
    Vec3 landing = landing(player.world(), e.projectile().location().position(), e.projectile().velocity());
    if (landing != null) {
      Loc at = Loc.of(player.world(), landing);
      MarkPort marks = MarkPort.current();
      if (!marks.renders(player) || !marks.box(getId().toString(), "landing", player, at.add(-0.3D, 0.01D, -0.3D),
          new Vec3(0.6D, 0.02D, 0.6D), MarkStyle.outline(RETICLE).seenThroughWalls(), 4)) {
        GearRigs.halo(this, at.add(0D, 0.1D, 0D), Vec3.UP, 0.6D, 0.6D, GearRigs.WARD, 6, FxKind.FUNCTIONAL, player,
            (PlayerRef viewer) -> viewer.uuid().equals(player.uuid()));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.action().isRightClick() || e.useItem() == UseResult.DENY
        || !ShotFilter.launcher(getConfig().launchers, e.item()) || !active(player)) {
      return;
    }
    RangedHeartseeker seeker = PairAbility.owned(RangedHeartseeker.ID, RangedHeartseeker.class);
    double range = (seeker == null ? getConfig().fallbackLockRange : seeker.getLockRange(seeker.getActiveLevel(player))) * 2D;
    LivingRef target = HeartseekerGuidance.lockCandidate(player, range);
    if (target != null && !Brews.outline(player, getId().toString(), target, RETICLE, getConfig().spotTicks)) {
      Brews.give(target, EffectInstance.of(GLOWING, getConfig().spotTicks, 0).withParticles(false));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    until.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    long millis = 0L;
    for (EffectInstance effect : Brews.effects(e.item())) {
      millis = Math.max(millis, effect.durationTicks() * 50L);
    }
    long now = System.currentTimeMillis();
    until.put(use.player().uuid(), now + millis);
    HudStatus.duration(use.player().uuid(), this, now, millis);
    return Outcome.INSTANT;
  }

  boolean active(PlayerRef player) {
    Long end = until.get(player.uuid());
    return end != null && end > System.currentTimeMillis();
  }

  /** Where an arrow loosed at {@code from} with {@code velocity} first meets a block, or null within the step budget. */
  static Vec3 landing(WorldRef world, Vec3 from, Vec3 velocity) {
    Vec3 at = from;
    Vec3 motion = velocity;
    for (int step = 0; step < MAX_STEPS; step++) {
      double length = motion.length();
      if (length > 0D) {
        BlockHit hit = world.rayTraceBlockHit(at, motion.normalize(), length, false);
        if (hit != null) {
          return hit.position();
        }
      }
      at = at.add(motion);
      motion = motion.multiply(DRAG).add(0D, -GRAVITY, 0D);
      if (at.y() < world.minHeight()) {
        return null;
      }
    }
    return null;
  }

  @ConfigDescription("A spider eye brews Night Vision into an Eagle Draught that marks shots and spots far targets.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long an Eagle Draught lasts when brewed at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the sight longer.")
    long[] draughtMillisByLevel = {180_000L, 300_000L, 480_000L};
    @ConfigDoc(value = "How long a spotted target glows, in ticks.", impact = "Higher values keep targets marked longer.")
    int spotTicks = 60;
    @ConfigDoc(value = "Lock range doubled for spotting when Heartseeker is disabled, in blocks.", impact = "Higher values spot farther.")
    double fallbackLockRange = 32D;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = "Only drawing a listed launcher spots targets; every shot still marks its landing.")
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
  }
}
