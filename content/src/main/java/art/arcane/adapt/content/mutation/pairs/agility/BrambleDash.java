package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Herbalism, second ability: an air dash or slide that passes creatures roots them in brambles that
 * prick them every half second. Players it passes are only slowed. Spaced by a cooldown.
 */
public final class BrambleDash extends PairAbility<BrambleDash.Config> {
  private static final Id CUE = Id.adapt("agility/bramble_dash");
  private static final Id OWNER = Id.adapt("agility/bramble_dash");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id BRAMBLE = Id.minecraft("sweet_berry_bush");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(this, this::watching, this::slid);

  public BrambleDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rose_bush"));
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
    statLore(v, Format.f(byLevel(getConfig().targetsByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().rootTicksByLevel, level) * 50L, 1), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  /** One dash or slide: whether it already caught something and started the cooldown, and how many it holds. */
  private static final class Pass {
    private final boolean slide;
    private final Set<UUID> slowed = new HashSet<>();
    private boolean started;
    private boolean refused;
    private int level;
    private int caught;

    private Pass(boolean slide) {
      this.slide = slide;
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  private boolean watching(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void dashed(AgilityDash.DashStart start) {
    PlayerRef player = start.player();
    if (isRuntimeRegistered() && watching(player)) {
      sweep(player, new Pass(false), getConfig().dashSweepTicks);
    }
  }

  private void slid(PlayerRef player) {
    sweep(player, new Pass(true), getConfig().slideSweepTicks);
  }

  private void sweep(PlayerRef player, Pass pass, int ticks) {
    int cap = byLevel(getConfig().targetsByLevel, getActiveLevel(player));
    PathSweep.follow(player, ticks, getConfig().reach, cap, () -> moving(player, pass),
        (LivingRef target) -> catchCreature(player, pass, target));
  }

  /** Whether the pass is still under way; also slows the players beside the path, which the sweep skips. */
  private boolean moving(PlayerRef player, Pass pass) {
    if (pass.refused || (pass.slide && !AgilityMoves.sliding(player))) {
      return false;
    }
    double reach = getConfig().reach;
    for (EntityRef near : player.nearbyEntities(reach, reach, reach)) {
      if (near instanceof PlayerRef other && !other.uuid().equals(player.uuid()) && !other.isDead()
          && !pass.slowed.contains(other.uuid()) && canDamageTarget(player, other) && begin(player, pass, other)) {
        pass.slowed.add(other.uuid());
        other.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, getConfig().playerSlowAmplifier));
        snare(player, other, getConfig().playerSlowTicks);
      }
    }
    return !pass.refused;
  }

  private boolean catchCreature(PlayerRef player, Pass pass, LivingRef target) {
    if (getActiveDamageLevel(player, target) <= 0 || !begin(player, pass, target)
        || pass.caught >= byLevel(getConfig().targetsByLevel, pass.level)) {
      return false;
    }
    int ticks = byLevel(getConfig().rootTicksByLevel, pass.level);
    if (!Roots.apply(this, target, ticks, player, 0D)) {
      return false;
    }
    pass.caught++;
    addStat(player, "agility.bramble-dash.rooted", 1);
    prick(player, target, ticks / getConfig().thornPeriodTicks);
    snare(player, target, ticks);
    return true;
  }

  /** The first contact of a pass fires the ability, which starts its cooldown; false once it was refused. */
  private boolean begin(PlayerRef player, Pass pass, LivingRef first) {
    if (pass.started) {
      return true;
    }
    if (pass.refused || !fire(player, first, first.location(), false, pass)) {
      pass.refused = true;
      return false;
    }
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Pass pass = context(Pass.class);
    if (pass == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    pass.started = true;
    pass.level = use.level();
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Vec3 run = player.velocity().withY(0D);
    Loc feet = player.location();
    cue(feet, new FxCue(CUE, AgilityMoves.args(this).number("dx", run.x()).number("dz", run.z())
        .flag("snare", false).color("vine", SkillMaterial.HERBALISM_LEAF).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.8F), 6, 0D, 0.1D, 0D, 0.6D, 0D)
            .sound(Sounds.BLOCK_SWEET_BERRY_BUSH_PICK_BERRIES, 0.8F, 0.7F));
    return Outcome.QUIET;
  }

  private void prick(PlayerRef player, LivingRef target, int pricks) {
    long period = getConfig().thornPeriodTicks;
    double damage = getConfig().thornDamage;
    for (int i = 1; i <= pricks; i++) {
      AdaptApi.scheduler().runEntity(target, () -> {
        if (player.isOnline() && target.isValid() && !target.isDead() && canDamageTarget(player, target)) {
          AbilityDamage.deal(target, damage, player);
        }
      }, period * i);
    }
  }

  /** Vines snap shut around the caught one's legs: the mod cue, and for everyone else bush blocks that rise and sink. */
  private void snare(PlayerRef player, LivingRef target, int ticks) {
    Loc feet = target.location();
    double width = Math.max(0.6D, target.width());
    cue(feet, new FxCue(CUE, AgilityMoves.args(this).flag("snare", true).number("ticks", ticks).number("width", width)
        .color("vine", SkillMaterial.HERBALISM_LEAF).color("thorn", SkillMaterial.HERBALISM_ROOT).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          fx.particle(Particles.dust(SkillMaterial.HERBALISM_ROOT, 0.7F), 4, 0D, 0.3D, 0D, width * 0.5D, 0D)
              .sound(Sounds.BLOCK_GRASS_BREAK, 0.6F, 0.6F);
          cage(player, feet, width, ticks);
        });
  }

  private void cage(PlayerRef player, Loc feet, double width, int ticks) {
    int rise = getConfig().vineRiseTicks;
    DisplayRig rig = DisplayRig.open(this, feet, 32D, ticks + rise + 2, FxKind.AESTHETIC, player,
        DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    BlockDisplayRef bush = rig.block(BRAMBLE, pose(width, 0.001D), null);
    if (bush == null) {
      rig.close();
      return;
    }
    rig.reveal();
    rig.pose(bush, pose(width, getConfig().vineHeight), rise);
    rig.later(Math.max(rise, ticks - rise), () -> rig.pose(bush, pose(width, 0.001D), rise));
    rig.later(ticks + rise, rig::close);
  }

  private static Transform pose(double width, double height) {
    double size = width + 0.3D;
    return new Transform(new Vec3(-size / 2D, 0D, -size / 2D), Quat.IDENTITY, new Vec3(size, height, size),
        Quat.IDENTITY);
  }

  @ConfigDescription("Dashing or sliding past creatures roots them in brambles that prick; players are only slowed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most creatures one dash or slide roots at levels 1, 2 and 3.", impact = "Higher values hold bigger packs.")
    int[] targetsByLevel = {4, 6, 8};
    @ConfigDoc(value = "Ticks a creature stays rooted at levels 1, 2 and 3.", impact = "Higher values hold them longer.")
    int[] rootTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Thorn damage a rooted creature takes each prick.", impact = "Higher values make the brambles hurt more.")
    double thornDamage = 1D;
    @ConfigDoc(value = "Ticks between thorn pricks.", impact = "Lower values prick more often.")
    int thornPeriodTicks = 10;
    @ConfigDoc(value = "How close to your path a creature must be, in blocks.", impact = "Higher values catch creatures further off the path.")
    double reach = 1.5D;
    @ConfigDoc(value = "Ticks after an air dash that creatures along the path are caught.", impact = "Higher values catch along more of a dash.")
    int dashSweepTicks = 12;
    @ConfigDoc(value = "Most ticks of a slide that creatures along the path are caught.", impact = "Higher values catch along more of a slide.")
    int slideSweepTicks = 30;
    @ConfigDoc(value = "Ticks of slowness a player beside your path gets.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Amplifier of that slowness; 1 is Slowness II.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 1;
    @ConfigDoc(value = "Ticks the plain-view brambles take to grow and to sink.", impact = "Higher values grow them slower.")
    int vineRiseTicks = 3;
    @ConfigDoc(value = "Height the plain-view brambles grow to, in blocks.", impact = "Higher values show taller brambles.")
    double vineHeight = 0.8D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
