package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Brewing, second ability: for a few seconds after you throw a harmful splash or lingering potion, an
 * air dash or slide hands that potion's harmful effects to the creatures it passes, up to a cap per bottle. No bottle is
 * spent or made, and a copy is never stronger than the bottle.
 */
public final class CarriedVenom extends PairAbility<CarriedVenom.Config> {
  private static final Id CUE = Id.adapt("agility/carried_venom");
  private static final Id OWNER = Id.adapt("agility/carried_venom");
  private static final Id SPLASH = Id.minecraft("splash_potion");
  private static final Id LINGERING = Id.minecraft("lingering_potion");
  private static final long TICK_MILLIS = 50L;
  private final Map<UUID, List<Bottle>> bottles = playerState();
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(this, this::watching, this::slid);

  public CarriedVenom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("poisonous_potato"));
  }

  @Override
  protected void onRuntimeActivated() {
    AgilityDash.onDash(OWNER, this::dashed);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().durationShareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().targetsByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().windowMillis, 0), 3);
  }

  /** One harmful bottle in flight or landed, the creatures it already reached and when it stops being carried. */
  private record Bottle(UUID id, List<EffectInstance> effects, Rgb color, long until, Set<UUID> reached) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef thrown = e.projectile();
    if (e.isCancelled() || !(thrown.shooter() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || (!SPLASH.equals(thrown.type()) && !LINGERING.equals(thrown.type()))) {
      return;
    }
    List<EffectInstance> harmful = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(thrown.item())) {
      if (Brews.harmful(effect.type()) && !Brews.instant(effect.type()) && !effect.isInfinite()) {
        harmful.add(effect);
      }
    }
    if (harmful.isEmpty()) {
      return;
    }
    Rgb color = thrown.item().potionContents().map(PotionContents::color).orElse(null);
    List<Bottle> mine = bottles.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayList<>());
    mine.removeIf((Bottle old) -> old.until() <= now());
    if (mine.size() >= getConfig().mostBottles) {
      mine.removeFirst();
    }
    mine.add(new Bottle(thrown.uuid(), harmful, color == null ? SkillMaterial.BREWING_GLASS : color,
        now() + getConfig().windowMillis / TICK_MILLIS, new HashSet<>()));
  }

  private static long now() {
    return AdaptApi.clock().tick();
  }

  private boolean watching(PlayerRef player) {
    return getActiveLevel(player) > 0 && carrying(player);
  }

  private boolean carrying(PlayerRef player) {
    List<Bottle> mine = bottles.get(player.uuid());
    if (mine == null) {
      return false;
    }
    mine.removeIf((Bottle old) -> old.until() <= now());
    return !mine.isEmpty();
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  private void dashed(AgilityDash.DashStart start) {
    PlayerRef player = start.player();
    if (isRuntimeRegistered() && watching(player)) {
      fire(player, null, player.location(), false, Boolean.FALSE);
    }
  }

  private void slid(PlayerRef player) {
    fire(player, null, player.location(), false, Boolean.TRUE);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Boolean slide = context(Boolean.class);
    List<Bottle> mine = bottles.get(player.uuid());
    if (slide == null || mine == null || mine.isEmpty()) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int cap = (int) byLevel(getConfig().targetsByLevel, level);
    double share = byLevel(getConfig().durationShareByLevel, level);
    Rgb color = mine.getFirst().color();
    Vec3 run = player.velocity().withY(0D);
    cue(player.location(), new FxCue(CUE, FxArgs.builder().color("potion", color).number("dx", run.x())
        .number("dz", run.z()).flag("hit", false).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.WITCH, 3, 0.3D));
    int ticks = slide ? getConfig().slideSweepTicks : getConfig().dashSweepTicks;
    PathSweep.follow(player, ticks, getConfig().reach, cap * mine.size(),
        () -> slide ? AgilityMoves.sliding(player) : true, (LivingRef target) -> pass(player, target, share, cap));
    return Outcome.QUIET;
  }

  /** Gives {@code target} each carried bottle that still has room and has not reached it; true when one did. */
  private boolean pass(PlayerRef player, LivingRef target, double share, int cap) {
    if (getActiveDamageLevel(player, target) <= 0) {
      return false;
    }
    boolean any = false;
    for (Bottle bottle : List.copyOf(bottles.getOrDefault(player.uuid(), List.of()))) {
      if (bottle.until() <= now() || bottle.reached().size() >= cap || !bottle.reached().add(target.uuid())) {
        continue;
      }
      List<EffectInstance> given = new ArrayList<>();
      for (EffectInstance effect : bottle.effects()) {
        given.add(Brews.stretched(effect, share));
      }
      Brews.dose(this, player, target, given);
      any = true;
    }
    if (any) {
      cue(target.location(), new FxCue(CUE, FxArgs.builder().color("potion", colorOf(player))
          .number("height", target.height()).number("width", target.width()).flag("hit", true).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.WITCH, 6, 0.4D));
    }
    return any;
  }

  private Rgb colorOf(PlayerRef player) {
    List<Bottle> mine = bottles.get(player.uuid());
    return mine == null || mine.isEmpty() ? SkillMaterial.BREWING_GLASS : mine.getFirst().color();
  }

  @ConfigDescription("After you throw a harmful potion, dashing or sliding past creatures hands them its harmful effects.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds after a harmful throw that dashes and slides still carry it.", impact = "Higher values keep a bottle carried longer.")
    long windowMillis = 8_000L;
    @ConfigDoc(value = "Share of the potion's duration a carried copy lasts, at levels 1, 2 and 3.", impact = "Higher values make carried effects last longer.")
    double[] durationShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Creatures one thrown bottle can reach by carrying, at levels 1, 2 and 3.", impact = "Higher values let one bottle poison more creatures.")
    int[] targetsByLevel = {3, 5, 7};
    @ConfigDoc(value = "How close a creature must be to your dash or slide path, in blocks.", impact = "Higher values catch creatures further off the path.")
    double reach = 1.5D;
    @ConfigDoc(value = "Ticks after an air dash that creatures along the path are checked.", impact = "Higher values carry the potion further along a dash.")
    int dashSweepTicks = 12;
    @ConfigDoc(value = "Ticks of a slide that creatures along the path are checked.", impact = "Higher values carry the potion further along a slide.")
    int slideSweepTicks = 30;
    @ConfigDoc(value = "Most thrown bottles carried at once.", impact = "Higher values let a throw spree stay carried.")
    int mostBottles = 4;
  }
}
