package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewThrows;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Brewing leading Excavation, first ability: a harmful splash or lingering potion you brewed, thrown standing, that
 * breaks on soft ground turns a square patch around it to quickmud. Mobs on it are rooted and take the brew's lasting
 * effects every second; players are slowed and kept from jumping except for a short window every few seconds. No
 * block changes.
 */
public final class Quickmud extends PairAbility<Quickmud.Config> {
  private static final String JUMP_SLOT = "quickmud_jump";
  private static final Id MUD_STEP = Id.minecraft("block.mud.step");
  private static final Id HONEY_SLIDE = Id.minecraft("block.honey_block.slide");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Set<TaskHandle> patches = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> jumpLockEnds = new ConcurrentHashMap<>();

  public Quickmud(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("packed_mud"));
  }

  @Override
  public void unregister() {
    for (TaskHandle patch : patches) {
      patch.cancel();
    }
    patches.clear();
    jumpLockEnds.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int size = byLevel(getConfig().sizeByLevel, level);
    statLore(v, size + "x" + size, 1);
    statLore(v, Format.duration(byLevel(getConfig().lifeMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    BlockRef hit = e.hitBlock();
    ItemRef potion = e.projectile().item();
    if (e.isCancelled() || hit == null || potion == null || !thrownBottle(potion)
        || !ExcavationSoftFall.isSoftGround(hit.type())) {
      return;
    }
    BrewThrows.Throw thrown = BrewThrows.at(e.projectile());
    PlayerRef thrower = Brews.brewerThrew(e.projectile(), potion);
    if (thrower == null || (thrown != null && thrown.sneaking()) || getActiveLevel(thrower) <= 0
        || !Brews.anyHarmful(Brews.effects(potion))) {
      return;
    }
    fire(thrower, null, hit.center(), false, new Patch(hit, potion));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    jumpLockEnds.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Patch patch = context(Patch.class);
    if (patch == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    int doseTicks = (int) (byLevel(c.doseMillisByLevel, level) / 50L);
    List<EffectInstance> effects = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(patch.potion())) {
      if (!effect.isInfinite() && !Brews.instant(effect.type())) {
        effects.add(Brews.withDuration(effect, Math.min(effect.durationTicks(), doseTicks)));
      }
    }
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef center = patch.ground();
    int half = byLevel(c.sizeByLevel, level) / 2;
    int lifeTicks = (int) (byLevel(c.lifeMillisByLevel, level) / 50L);
    Box area = new Box(center.x() - half, center.y() + c.feetBelow, center.z() - half, center.x() + half + 1D,
        center.y() + 1D + c.feetAbove, center.z() + half + 1D);
    AtomicInteger passes = new AtomicInteger(Math.max(1, lifeTicks / c.passTicks));
    AtomicInteger round = new AtomicInteger();
    int passesPerDose = Math.max(1, c.doseTicks / c.passTicks);
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    task.set(AdaptApi.scheduler().repeatAt(center.location(), () -> {
      boolean dose = round.getAndIncrement() % passesPerDose == 0;
      for (EntityRef entity : center.world().entitiesIn(area, (EntityRef candidate) -> candidate instanceof LivingRef)) {
        hold(player, (LivingRef) entity, effects, dose);
      }
      if (passes.decrementAndGet() <= 0 && task.get() != null) {
        task.get().cancel();
        patches.remove(task.get());
      }
    }, 0L, c.passTicks));
    if (task.get() != null) {
      patches.add(task.get());
    }
    cue(player, patch, half * 2 + 1, lifeTicks);
    return Outcome.QUIET;
  }

  /** One pass over a creature on the patch: mobs are rooted, players slowed and jump locked, and every second dosed. */
  private void hold(PlayerRef owner, LivingRef target, List<EffectInstance> effects, boolean dose) {
    if (target.uuid().equals(owner.uuid()) || !target.isValid() || target.isDead()) {
      return;
    }
    Config c = getConfig();
    if (target instanceof PlayerRef victim) {
      if (!TargetRules.harmable(this, owner, victim)) {
        return;
      }
      victim.addEffect(EffectInstance.of(SLOWNESS, c.passTicks * 2, c.playerSlownessAmplifier).withAmbient(true));
      lockJump(victim);
    } else {
      Roots.apply(this, target, c.passTicks * 2, owner, 0D);
    }
    if (dose) {
      Brews.dose(this, owner, target, effects);
    }
  }

  /**
   * Keeps a player from jumping for the jump gap, then leaves a free window to jump out before locking again, so a
   * player on the patch can always leave.
   */
  private void lockJump(PlayerRef victim) {
    Config c = getConfig();
    long now = AdaptApi.clock().tick();
    long gapTicks = c.playerJumpGapMillis / 50L;
    long windowTicks = c.playerJumpWindowMillis / 50L;
    Long lockEnd = jumpLockEnds.get(victim.uuid());
    if (lockEnd != null && now < lockEnd + windowTicks) {
      return;
    }
    AdaptAttributeService.get().applyTimed(victim, getId().toString(), JUMP_SLOT, Attributes.JUMP_STRENGTH, -1D,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, (int) gapTicks);
    jumpLockEnds.put(victim.uuid(), now + gapTicks);
  }

  private void cue(PlayerRef player, Patch patch, int size, int ticks) {
    Loc top = patch.ground().location().add(0.5D, 1D, 0.5D);
    Rgb color = BrewFx.color(patch.potion());
    Id block = patch.ground().type();
    BlockStateRef state = patch.ground().state();
    cue(top, new FxCue(BrewingDeclarations.Cues.QUICKMUD, FxArgs.builder().integer("ticks", ticks)
            .integer("size", size).id("block", block).color("color", color).build()),
        FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player,
        (FxEmitter fallback) -> bubbling(top, size, ticks, state, player, fallback));
  }

  /** The plain patch: ground dust churning across the square once a second, with a squelch now and then. */
  private void bubbling(Loc top, int size, int ticks, BlockStateRef state, PlayerRef player, FxEmitter fallback) {
    double spread = size * 0.4D;
    int dust = Math.min(getConfig().fallbackDust, size * size);
    fallback.particle(Particles.blockCrack(state), dust, 0D, 0.05D, 0D, spread, 0D).sound(MUD_STEP, 0.7F, 0.8F);
    DisplayRig rig = DisplayRig.open(this, top, 8D, ticks + 2, FxKind.FUNCTIONAL, player, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    rig.reveal();
    for (int tick = 20; tick < ticks; tick += 20) {
      boolean squelch = (tick / 20) % 2 == 0;
      rig.later(tick, () -> {
        fallback.particle(Particles.blockCrack(state), dust / 2, 0D, 0.05D, 0D, spread, 0D)
            .particle(Particles.BUBBLE_POP, 3, 0D, 0.1D, 0D, spread * 0.6D, 0D);
        if (squelch) {
          fallback.sound(HONEY_SLIDE, 0.5F, 0.9F);
        }
      });
    }
  }

  private static boolean thrownBottle(ItemRef potion) {
    return Potions.Type.SPLASH.material().equals(potion.type()) || Potions.Type.LINGERING.material().equals(potion.type());
  }

  private record Patch(BlockRef ground, ItemRef potion) {
  }

  @ConfigDescription("A harmful splash or lingering potion you brewed that breaks on soft ground turns a patch of it to quickmud that roots mobs and doses everything on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Side of the square patch at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more creatures.")
    int[] sizeByLevel = {3, 5, 7};
    @ConfigDoc(value = "How long the patch lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold creatures longer.")
    long[] lifeMillisByLevel = {6_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "How long each dose of the brew lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave creatures affected longer after the patch.")
    long[] doseMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "How long a player on the patch is kept from jumping before a jump window opens, in milliseconds.", impact = "Higher values hold players longer between escapes.")
    long playerJumpGapMillis = 1_500L;
    @ConfigDoc(value = "How long the jump window stays open, in milliseconds.", impact = "Higher values make escaping easier.")
    long playerJumpWindowMillis = 500L;
    @ConfigDoc(value = "Slowness amplifier given to players on the patch; 2 is Slowness III.", impact = "Higher values slow players more.")
    int playerSlownessAmplifier = 2;
    @ConfigDoc(value = "Ticks between checks of the creatures on the patch.", impact = "Lower values grab creatures sooner but cost more per tick.")
    int passTicks = 5;
    @ConfigDoc(value = "Ticks between doses of the brew.", impact = "Lower values dose more often.")
    int doseTicks = 20;
    @ConfigDoc(value = "How far below the patch top a creature's feet may be and still count as on it, in blocks.", impact = "Higher values catch creatures sunk into snow or soul sand.")
    double feetBelow = 0.5D;
    @ConfigDoc(value = "How far above the patch top a creature's feet may be and still count as on it, in blocks.", impact = "Higher values also catch creatures mid jump.")
    double feetAbove = 1D;
    @ConfigDoc(value = "Most ground dust particles a plain client sees at once.", impact = "Higher values show a thicker patch without the Adapt client.")
    int fallbackDust = 24;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
