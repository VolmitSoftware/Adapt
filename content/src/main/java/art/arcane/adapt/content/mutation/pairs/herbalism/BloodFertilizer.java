package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryShield;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismLuck;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Tragoul, second ability: when your food is too low for Wildgrowth to pay, its growth goes on paid
 * with blood from your Crimson Tide reservoir instead.
 */
public final class BloodFertilizer extends PairAbility<BloodFertilizer.Config> {
  private static final Id POLLEN = Id.adapt("pollen");
  private static final Rgb CRIMSON = new Rgb(170, 20, 30);
  private final Map<UUID, Double> owed = new ConcurrentHashMap<>();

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
      if (player != null && player.foodLevel() <= getConfig().foodThreshold && getActiveLevel(player) > 0) {
        withPlayerThread(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    owed.remove(e.player().uuid());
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
    for (int sample = 0; sample < getConfig().samplesPerPulse; sample++) {
      double angle = random.nextDouble(Math.PI * 2D);
      double distance = random.nextDouble(Math.max(0.5D, radius));
      BlockRef column = player.world().blockAt(center.add(Math.sin(angle) * distance, 0D, Math.cos(angle) * distance));
      for (int dy = -1; dy <= 1; dy++) {
        BlockRef crop = column.relative(0, dy, 0);
        BlockStateRef state = crop.state();
        if (state.age() < 0 || state.age() >= state.maxAge()) {
          continue;
        }
        double debt = owed.getOrDefault(player.uuid(), 0D) + perStep;
        if (debt >= 1D && tide.draw(player, 1D) < 1D) {
          return grown > 0 ? Outcome.INSTANT : Outcome.MISSED;
        }
        owed.put(player.uuid(), debt >= 1D ? debt - 1D : debt);
        int stage = HerbalismParts.grow(this, player, crop, 1);
        if (stage > 0) {
          HerbalismLuck.luckySparkle(this, player, crop.location(), POLLEN, CRIMSON, Sounds.BLOCK_ROOTED_DIRT_PLACE,
              (FxEmitter ignored) -> {
              });
        }
        grown += stage;
        break;
      }
    }
    if (grown > 0) {
      HerbalismHungryShield.hudFlash(player, CRIMSON);
      drain(player, tide, bloodBefore);
    }
    return grown > 0 ? Outcome.INSTANT : Outcome.MISSED;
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
        .color(HudWidgets.COLOR, CRIMSON)
        .integer(HudWidgets.TICKS, 40)
        .build());
  }

  @ConfigDescription("Wildgrowth's growth is paid with blood from your reservoir once your food is too low.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Growth steps one point of blood pays for at levels 1, 2 and 3.", impact = "Higher values make blood last longer.")
    int[] stepsPerBloodByLevel = {2, 3, 4};
    @ConfigDoc(value = "Food level at or under which blood pays instead, matching Wildgrowth's food floor.", impact = "Higher values switch to blood sooner.")
    int foodThreshold = 10;
    @ConfigDoc(value = "Spots looked at for a growing crop each pulse.", impact = "Higher values grow more per pulse and cost more blood.")
    int samplesPerPulse = 8;
  }
}
