package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryKeenEye;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Discovery leading Taming, first ability: Keen Eye outlines chests and spawners near each of your pets, and from
 * level 2 a pet that enters a new biome or structure first earns you a Trailblazer reward.
 */
public final class PackScouts extends PassiveSurvey<PackScouts.Config> {
  private final Cooldowns pulses = cooldowns();
  private final FirstSight firsts = new FirstSight("pack-scouts");

  public PackScouts(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chest_minecart"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
    statLore(v, pets(level), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && pulses.isReady(player.uuid(), getConfig().pulseMillis)) {
        pulses.mark(player.uuid());
        AdaptApi.scheduler().runEntity(player, () -> survey(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pulses.clear(e.player().uuid());
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  protected @Nullable String show(PlayerRef player, int level) {
    List<LivingRef> pack = TamePets.near(player, getConfig().petRange);
    StringBuilder finds = new StringBuilder();
    int ticks = (int) (getConfig().pulseMillis / 50L) + 10;
    for (LivingRef pet : pack.subList(0, Math.min(pets(level), pack.size()))) {
      for (BlockRef block : KeenEyeFinds.around(pet.location(), reach(level), getConfig().maxOutlinesPerPet, KeenEyeScan::isTarget)) {
        KeenEyeScan.glimmer(this, player, block,
            KeenEyeScan.isSpawner(block.type()) ? DiscoveryKeenEye.SPAWNER_COLOR : DiscoveryKeenEye.CHEST_COLOR, ticks);
        MarkViews.tether(getId().toString(), "tether-" + block.pos(), player, pet.location().add(0D, 0.5D, 0D), block.center(),
            DiscoveryKeenEye.CHEST_COLOR, ticks);
        finds.append(block.pos()).append(';');
      }
      if (level >= getConfig().trailblazerFromLevel) {
        FirstSight.Visit visit = firsts.check(getPlayer(player), pet.location());
        if (visit != null) {
          reward(player);
          finds.append(visit.type()).append(';');
        }
      }
    }
    return finds.isEmpty() ? null : finds.toString();
  }

  private void reward(PlayerRef player) {
    player.giveExp(getConfig().experiencePerVisit);
    AdaptAttributeService.get().applyTimed(player, getId().toString(), "speed", Attributes.MOVEMENT_SPEED,
        getConfig().speedBonus, AttributeOperation.ADD_MULTIPLIED_TOTAL, getConfig().speedTicks);
  }

  @Override
  public void unregister() {
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  int pets(int level) {
    return Math.max(1, byLevel(getConfig().petsByLevel, level));
  }

  @ConfigDescription("Keen Eye outlines chests and spawners near your pets, and their first visits earn you rewards.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Outline reach around each pet at levels 1, 2 and 3, in blocks.", impact = "Higher values outline more around each pet.")
    int[] reachByLevel = {8, 12, 16};
    @ConfigDoc(value = "Pets that scout at levels 1, 2 and 3.", impact = "Higher values scout with more pets.")
    int[] petsByLevel = {2, 3, 4};
    @ConfigDoc(value = "The level from which a pet's first visit earns a reward.", impact = "Lower values give the reward sooner.")
    int trailblazerFromLevel = 2;
    @ConfigDoc(value = "How far from you a pet can be and still scout, in blocks.", impact = "Higher values let pets range farther.")
    double petRange = 48D;
    @ConfigDoc(value = "Most outlines around one pet per pulse.", impact = "Lower values send fewer outlines.")
    int maxOutlinesPerPet = 4;
    @ConfigDoc(value = "Experience points a pet's first visit pays you.", impact = "Higher values pay more per visit.")
    int experiencePerVisit = 10;
    @ConfigDoc(value = "Movement speed added after a pet's first visit, as a share.", impact = "Higher values make the burst faster.")
    double speedBonus = 0.2D;
    @ConfigDoc(value = "How long the speed burst lasts, in ticks.", impact = "Higher values keep the burst longer.")
    int speedTicks = 100;
    @ConfigDoc(value = "Milliseconds between scouting pulses.", impact = "Higher values scout less often.")
    long pulseMillis = 2000L;
  }
}
