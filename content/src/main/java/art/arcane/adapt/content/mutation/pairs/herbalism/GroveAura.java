package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Herbalism leading Axes, second ability: the growth around you also ages the saplings near you, one stage at a time. */
public final class GroveAura extends PairAbility<GroveAura.Config> {
  private static final String STAGE = "stage";
  private static final Id PROPAGULE = Id.minecraft("mangrove_propagule");
  private static final int MAX_SEARCHED = 2048;
  private final Map<UUID, Long> lastPulse = new ConcurrentHashMap<>();

  public GroveAura(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_leaves"));
    requires(HerbalismGrowthAura.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().intervalMillisByLevel, level), 0), 1);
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
    long now = System.currentTimeMillis();
    for (PlayerProfile learner : learnedCandidates(now)) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> pulse(player, now));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lastPulse.remove(e.player().uuid());
  }

  private void pulse(PlayerRef player, long now) {
    int level = getActiveLevel(player);
    if (level <= 0 || HerbalismParts.level(HerbalismGrowthAura.ID, player) <= 0) {
      return;
    }
    Long last = lastPulse.get(player.uuid());
    if (last != null && now - last < byLevel(getConfig().intervalMillisByLevel, level)) {
      return;
    }
    lastPulse.put(player.uuid(), now);
    List<BlockRef> saplings = saplings(player);
    if (!saplings.isEmpty()) {
      fire(player, null, player.location(), false, new Grove(saplings));
    }
  }

  private List<BlockRef> saplings(PlayerRef player) {
    List<BlockRef> found = new ArrayList<>();
    int reach = getConfig().radius;
    int height = getConfig().heightRange;
    int searched = 0;
    BlockRef origin = player.world().blockAt(player.location());
    WorldRef world = origin.world();
    for (int ring = 0; ring <= reach && found.size() < getConfig().saplingsPerPulse && searched < MAX_SEARCHED; ring++) {
      for (int x = -ring; x <= ring && found.size() < getConfig().saplingsPerPulse; x++) {
        for (int z = -ring; z <= ring && found.size() < getConfig().saplingsPerPulse; z++) {
          if (Math.max(Math.abs(x), Math.abs(z)) != ring || !world.isChunkLoaded((origin.x() + x) >> 4, (origin.z() + z) >> 4)) {
            continue;
          }
          for (int y = -height; y <= height && found.size() < getConfig().saplingsPerPulse; y++) {
            searched++;
            BlockRef block = origin.relative(x, y, z);
            if (sapling(block.type())) {
              found.add(block);
            }
          }
        }
      }
    }
    return found;
  }

  @Override
  public Outcome run(BlockUse use) {
    Grove grove = context(Grove.class);
    PlayerRef player = use.player();
    if (grove == null) {
      return Outcome.MISSED;
    }
    int aged = 0;
    for (BlockRef block : grove.saplings()) {
      if (!sapling(block.type()) || !AdaptApi.scheduler().owns(block.location())
          || !HerbalismGrowthPulses.mayGrow(this, player, block)) {
        continue;
      }
      BlockStateRef state = block.state();
      if (HerbalismFidelity.grow(block, 1)) {
        XpProvenance.recordBonemeal(block);
        HerbalismGrowthAura.growFx(this, player, block, false);
        aged++;
        continue;
      }
      if ("0".equals(state.property(STAGE))) {
        block.setState(state.with(STAGE, "1"), true);
        XpProvenance.recordBonemeal(block);
      } else if (!block.applyBoneMeal(BlockFace.UP)) {
        continue;
      }
      fx(block.center(), FxPriority.AMBIENT, FxKind.AESTHETIC, player).particle(Particles.HAPPY_VILLAGER, 4, 0.3D, 0.3D, 0.3D, 0D, 0D);
      aged++;
    }
    return aged > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean sapling(Id type) {
    return type.path().endsWith("_sapling") || type.equals(PROPAGULE);
  }

  private record Grove(List<BlockRef> saplings) {
  }

  @ConfigDescription("Saplings near you grow one stage at a time while Wildgrowth is around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time between sapling stages at levels 1, 2 and 3, in milliseconds.", impact = "Lower values grow trees sooner.")
    long[] intervalMillisByLevel = {20_000L, 15_000L, 10_000L};
    @ConfigDoc(value = "How far from you saplings are aged, in blocks.", impact = "Higher values tend a wider grove.")
    int radius = 8;
    @ConfigDoc(value = "How far above and below you saplings are looked for, in blocks.", impact = "Higher values tend saplings on slopes.")
    int heightRange = 3;
    @ConfigDoc(value = "Most saplings aged per stage.", impact = "Higher values tend more saplings at once.")
    int saplingsPerPulse = 6;
  }
}
