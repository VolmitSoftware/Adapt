package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Tragoul, second ability: pay for crop growth from the reservoir while tending the field or low on food.
 */
public final class BloodFertilizer extends PairAbility<BloodFertilizer.Config> {
  private static final int FED_CUES = 3;
  private static final double FEED_RADIUS = 0.4D;
  private static final Rgb BLOOD = new Rgb(138, 30, 30);
  private static final Id HONEY_PLACE = Id.minecraft("block.honey_block.place");

  public BloodFertilizer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_roots"));
    requires(Wildgrowth.ID);
    setInterval(850);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stepsPerBloodByLevel, level), 1);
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
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> {
          if (getActiveLevel(player) > 0 && (player.foodLevel() <= getConfig().foodThreshold
              || (player.isSneaking() && ItemKinds.isHoe(player.inventory().mainHand())))) {
            fire(player, null, player.location(), false);
          }
        });
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Wildgrowth wildgrowth = PairAbility.owned(Wildgrowth.ID, Wildgrowth.class);
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    int growthLevel = wildgrowth == null || !wildgrowth.isEnabled() ? 0 : wildgrowth.getActiveLevel(player);
    if (growthLevel <= 0 || tide == null || !tide.isEnabled() || tide.blood(player) <= 0D) {
      return Outcome.MISSED;
    }
    double perStep = 1D / Math.max(1, byLevel(getConfig().stepsPerBloodByLevel, use.level()));
    double radius = wildgrowth.getRadius(growthLevel);
    double bloodBefore = tide.blood(player);
    Loc center = player.location();
    ThreadLocalRandom random = ThreadLocalRandom.current();
    int grown = 0;
    int fed = 0;
    int samples = Math.clamp(getConfig().samplesPerPulse, 0, 64);
    for (int sample = 0; sample < samples && tide.blood(player) >= perStep; sample++) {
      double angle = random.nextDouble(Math.PI * 2D);
      double distance = random.nextDouble(Math.max(0.5D, radius));
      Loc point = center.add(Math.sin(angle) * distance, 0D, Math.cos(angle) * distance);
      if (!player.world().isChunkLoaded(point.blockX() >> 4, point.blockZ() >> 4)
          || !AdaptApi.scheduler().owns(point)) {
        continue;
      }
      BlockRef column = player.world().blockAt(point);
      for (int dy = -1; dy <= 1; dy++) {
        BlockRef crop = column.relative(0, dy, 0);
        BlockStateRef state = crop.state();
        if (!HerbalismGrowables.isCrop(crop.type()) || state.age() < 0 || state.age() >= state.maxAge()) {
          continue;
        }
        double paid = tide.draw(player, perStep);
        if (paid < perStep) {
          if (paid > 0D) {
            tide.fill(player, paid);
          }
          break;
        }
        int stage = HerbalismParts.grow(this, player, crop, 1);
        if (stage == 0) {
          tide.fill(player, paid);
          continue;
        }
        if (stage > 0 && fed < FED_CUES) {
          feedFx(player, crop, fed == 0);
          fed++;
        }
        grown += stage;
        break;
      }
    }
    if (grown > 0) {
      drain(player, tide, bloodBefore);
    }
    return grown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Blood veins seep out over the soil of a crop it fed; only the first of a pulse is heard. */
  private void feedFx(PlayerRef player, BlockRef crop, boolean sound) {
    HerbalismFidelity.cue(this, crop.location().add(0.5D, 0.02D, 0.5D), "blood_feed",
        FxArgs.builder().number("radius", FEED_RADIUS).flag("sound", sound).build(), FxPriority.AMBIENT,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
          emitter.particle(Particles.dust(BLOOD, 1F), 3, 0D, 0.03D, 0D, 0.3D, 0D);
          if (sound) {
            emitter.sound(HONEY_PLACE, 0.25F, 0.66F);
          }
        });
  }

  /** The reservoir meter drains on the HUD from what the pulse started with to what is left. */
  private static void drain(PlayerRef player, CrimsonTide tide, double before) {
    ScreenPort screen = ScreenPort.current();
    double capacity = tide.getReservoirHealth(tide.getActiveLevel(player));
    if (capacity <= 0D || !screen.renders(player)) {
      return;
    }
    screen.hud(player, HudWidgets.METER, FxArgs.builder()
        .number(HudWidgets.FROM, Math.min(1D, before / capacity))
        .number(HudWidgets.VALUE, Math.min(1D, tide.blood(player) / capacity))
        .text(HudWidgets.KEY, CrimsonTide.RESERVOIR_KEY)
        .color(HudWidgets.COLOR, SkillMaterial.TRAGOUL_BLOOD)
        .integer(HudWidgets.TICKS, 0)
        .build());
  }

  @ConfigDescription("Crouch with a hoe to spend blood on nearby crops. Blood also feeds Wildgrowth when food runs low. Only successful growth costs blood.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Growth steps one point of blood pays for at levels 1, 2 and 3.", impact = "Higher values make blood last longer.")
    int[] stepsPerBloodByLevel = {2, 3, 4};
    @ConfigDoc(value = "Food level at or under which blood pays instead, matching Wildgrowth's food floor.", impact = "Higher values switch to blood sooner.")
    int foodThreshold = 10;
    @ConfigDoc(value = "Spots looked at for a growing crop each pulse.", impact = "Higher values grow more per pulse and cost more blood.")
    int samplesPerPulse = 8;
  }
}
