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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Stealth leading Herbalism, first ability: every field and forest floor is cover. Walking or sneaking with your feet
 * in plants hides you from every mob that is not right beside you, and from level 2 each step onto bare grass sprouts
 * more of it.
 */
public final class TallGrass extends PairAbility<TallGrass.Config> {
  static final Id CUE = StealthDeclarations.cue("tall_grass");
  private static final Id GRASS_BLOCK = Id.minecraft("grass_block");
  private static final Id SHORT_GRASS = Id.minecraft("short_grass");
  private static final Id FERN = Id.minecraft("fern");
  private static final Id TALL_GRASS = Id.minecraft("tall_grass");
  private static final String UPPER_HALF = "upper";
  private static final long COVER_MEMORY_MILLIS = 50L;

  private final Map<UUID, CoverMemory> remembered = playerState();
  private Subscription detection = Subscription.NONE;
  private Subscription concealment = Subscription.NONE;
  private Subscription walking = Subscription.NONE;

  /** Whether a player stood in cover at {@code at}, kept briefly so a scan of many mobs asks the world once. */
  private record CoverMemory(long at, boolean covered) {
  }

  public TallGrass(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("short_grass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.f(c.watcherRange, 0), 1);
    statLore(v, onOff(level >= c.sproutFromLevel), 2);
    statLore(v, onOff(level >= c.tallFromLevel), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    detection = StealthCore.contributeDetection(getId(), this::detectionScale);
    concealment = StealthCore.concealment(getId(), this::concealed);
    walking = UmbralForm.allowWalking(getId(), this::hidden);
  }

  @Override
  public void unregister() {
    detection.cancel();
    concealment.cancel();
    walking.cancel();
    remembered.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Mobs beyond the watcher range cannot notice a player walking or sneaking in cover; nearer ones judge as usual. */
  private double detectionScale(PlayerRef player, MobRef mob) {
    if (!hidden(player) || mob.location().distance(player.location()) <= getConfig().watcherRange) {
      return 1D;
    }
    return 0D;
  }

  /** While in cover an upright stance counts as sneaking for mobs farther than the watcher range. */
  private StealthCore.@Nullable Conceal concealed(PlayerRef player) {
    return hidden(player) ? new StealthCore.Conceal(true, false, 1D, getConfig().watcherRange, true) : null;
  }

  private boolean hidden(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || player.isSprinting()) {
      return false;
    }
    long now = AdaptApi.clock().millis();
    CoverMemory last = remembered.get(player.uuid());
    if (last != null && now - last.at() < COVER_MEMORY_MILLIS) {
      return last.covered();
    }
    boolean covered = PlantCover.covered(player);
    remembered.put(player.uuid(), new CoverMemory(now, covered));
    return covered;
  }

  /** Silent Step refuses targets only while sneaking or veiled, so a walker in cover is refused here. A creature that was hurt still turns on its attacker. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef player) || !(e.entity() instanceof MobRef mob)
        || e.reason() == EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY
        || e.reason() == EntityTargetEvent.Reason.TARGET_ATTACKED_NEARBY_ENTITY
        || LoseTarget.seesThrough(mob) || detectionScale(player, mob) > 0D) {
      return;
    }
    e.setCancelled(true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!e.changedBlock() || e.isCancelled()) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || player.isSprinting()) {
      return;
    }
    Loc to = e.to();
    BlockRef feet = to.world().blockAt(to);
    if (level >= getConfig().sproutFromLevel && fire(player, null, feet.center(), false, feet)) {
      return;
    }
    if (PlantCover.plant(feet.type()) || PlantCover.plant(feet.relative(0, 1, 0).type())) {
      cue(player, feet, feet.type(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef feet = context(BlockRef.class);
    PlayerRef player = use.player();
    Config c = getConfig();
    if (feet == null) {
      return Outcome.MISSED;
    }
    BlockRef head = feet.relative(0, 1, 0);
    if (!GRASS_BLOCK.equals(feet.relative(0, -1, 0).type()) || !feet.isAir() || !head.isAir()
        || !canBlockPlace(player, feet.location())) {
      return Outcome.MISSED;
    }
    Id grown = SHORT_GRASS;
    boolean tall = false;
    if (use.level() >= c.tallFromLevel) {
      double roll = ThreadLocalRandom.current().nextDouble();
      if (roll < c.tallChance && canBlockPlace(player, head.location())) {
        grown = TALL_GRASS;
        tall = true;
      } else if (roll < c.tallChance + c.fernChance) {
        grown = FERN;
      }
    }
    if (tall) {
      BlockStateRef lower = AdaptApi.platform().host().items().blockState(TALL_GRASS);
      feet.setState(lower, false);
      head.setState(lower.with("half", UPPER_HALF), true);
    } else {
      feet.setType(grown, true);
    }
    cue(player, feet, grown, true);
    addStat(player, "stealth.tall-grass.sprouts", 1);
    return Outcome.QUIET;
  }

  private void cue(PlayerRef player, BlockRef at, Id plant, boolean sprout) {
    FxArgs args = FxArgs.builder().id("plant", plant).flag("sprout", sprout).build();
    cue(at.location().add(0.5D, 0D, 0.5D), new FxCue(CUE, args), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          if (sprout) {
            fx.particle(Particles.HAPPY_VILLAGER, 4, 0D, 0.2D, 0D, 0.25D, 0D);
            fx.sound(Sounds.BLOCK_GRASS_PLACE, 0.5F, 1.1F);
          } else {
            fx.particle(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.6F), 2, 0D, 0.3D, 0D, 0.3D, 0D);
          }
        });
  }

  @ConfigDescription("Walking or sneaking in plants hides you from mobs that are not close, and from level 2 grass sprouts where you step.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Only a mob within this many blocks can see you while you walk or sneak in plants.", impact = "Higher values let mobs see you from farther away.")
    double watcherRange = 2D;
    @ConfigDoc(value = "Level from which each step onto a bare grass block sprouts short grass.", impact = "Lower values unlock the sprouting sooner.")
    int sproutFromLevel = 2;
    @ConfigDoc(value = "Level from which a sprout may also be a fern or tall grass.", impact = "Lower values unlock the taller growth sooner.")
    int tallFromLevel = 3;
    @ConfigDoc(value = "Chance a sprout at the top level is tall grass.", impact = "Higher values grow more tall grass.")
    double tallChance = 0.25D;
    @ConfigDoc(value = "Chance a sprout at the top level is a fern, after tall grass.", impact = "Higher values grow more ferns.")
    double fernChance = 0.25D;
  }
}
