package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismField;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Set;

/**
 * Herbalism leading Tragoul, first ability: a Compost Cascade takes the rotten flesh, bones and Bone Harvest globes on
 * the ground around it, and each globe grows the crops in the cascade's reach.
 */
public final class GraveCompost extends PairAbility<GraveCompost.Config> {
  private Subscription cascadeHook = Subscription.NONE;

  private static final DataKey<Byte> GLOBE = DataKey.adapt("tragoul-globe", DataCodecs.BYTE);
  private static final Set<Id> REMAINS = Set.of(Id.minecraft("rotten_flesh"), Id.minecraft("bone"));
  private static final int SCAN_BUDGET = 8192;

  public GraveCompost(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int stages = byLevel(getConfig().stagesPerGlobeByLevel, level);
    statLore(v, stages >= getConfig().fullStages ? "All" : Integer.toString(stages), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    cascadeHook = HerbalismCompostCascade.PRESSES.before(this, (PlayerRef player) -> {
      BlockRef composter = HerbalismG4Parts.pressTarget(player);
      if (composter != null && getActiveLevel(player) > 0) {
        fire(player, null, composter.center(), false, composter);
      }
    });
  }

  @Override
  public void unregister() {
    cascadeHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    BlockRef composter = HerbalismG4Parts.cascadeTarget(e);
    if (composter != null && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, composter.center(), false, composter);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef composter = context(BlockRef.class);
    PlayerRef player = use.player();
    HerbalismCompostCascade cascade = PairAbility.owned(HerbalismCompostCascade.ID, HerbalismCompostCascade.class);
    int cascadeLevel = HerbalismParts.level(HerbalismCompostCascade.ID, player);
    if (composter == null || cascade == null || cascadeLevel <= 0) {
      return Outcome.MISSED;
    }
    double radius = Math.min(getConfig().maxReach, cascade.getRadius(cascadeLevel));
    int remains = 0;
    int globes = 0;
    for (EntityRef entity : composter.world().nearbyEntities(composter.center().position(), radius, 3D, radius)) {
      if (!(entity instanceof ItemEntityRef item) || !item.isValid()) {
        continue;
      }
      if (item.data().has(GLOBE)) {
        globes++;
        item.remove();
      } else if (REMAINS.contains(item.item().type())) {
        remains += item.item().amount();
        item.remove();
      }
    }
    if (remains <= 0 && globes <= 0) {
      return Outcome.MISSED;
    }
    HerbalismG4Parts.fill(composter, remains / Math.max(1, getConfig().remainsPerLevel));
    if (globes > 0) {
      int stages = byLevel(getConfig().stagesPerGlobeByLevel, use.level()) * globes;
      int[] left = {getConfig().maxCropsPerCascade};
      HerbalismField.scan(composter.world(), composter.center(), radius, SCAN_BUDGET, (BlockRef crop) -> {
        BlockStateRef state = crop.state();
        if (left[0] > 0 && state.age() >= 0 && state.age() < state.maxAge()
            && HerbalismParts.grow(this, player, crop, stages) > 0) {
          left[0]--;
        }
      });
    }
    cue(composter.center(), new FxCue(Id.adapt("herbalism/compost_fill"), FxArgs.builder().id("accent", Id.adapt("soul_wisp")).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .particle(Particles.SOUL, 8, 0, 0.5D, 0, 0.5D, 0.02D)
            .sound(Sounds.BLOCK_BONE_BLOCK_PLACE, 0.6F, 0.8F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Compost Cascade takes rotten flesh, bones and Bone Harvest globes; globes grow the crops in its reach.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Growth stages each globe gives the crops in reach at levels 1, 2 and 3.", impact = "Higher values ripen the field faster per globe.")
    int[] stagesPerGlobeByLevel = {1, 2, 16};
    @ConfigDoc(value = "Stages at or above which a globe counts as growing crops fully.", impact = "Only changes how the stat reads.")
    int fullStages = 16;
    @ConfigDoc(value = "Rotten flesh or bones for each composter level.", impact = "Lower values fill the composter faster.")
    int remainsPerLevel = 2;
    @ConfigDoc(value = "Farthest from the composter remains are taken and crops grown, in blocks, at most the cascade's own reach.", impact = "Higher values reach further at more work per cascade.")
    double maxReach = 8D;
    @ConfigDoc(value = "Most crops one cascade grows from globes.", impact = "Lower values keep each cascade's work small.")
    int maxCropsPerCascade = 96;
  }
}
