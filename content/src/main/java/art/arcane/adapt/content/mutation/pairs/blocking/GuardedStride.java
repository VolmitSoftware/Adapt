package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Agility, second ability: a raised shield no longer slows you to a crawl. You walk at a steady pace
 * behind it and step up single blocks, as Vault clears them.
 */
public final class GuardedStride extends PairAbility<GuardedStride.Config> {
  private static final double BLOCKING_PACE = 0.2D;
  private static final String SPEED_SLOT = "stride";
  private static final String STEP_SLOT = "step";
  private final Set<UUID> striding = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Boolean> raised = playerState();

  public GuardedStride(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
    needs(PlatformNeed.partialAttribute(Attributes.STEP_HEIGHT, "no step height while blocking"));
    setInterval(250);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    striding.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().paceByLevel, level), 0), 1);
  }

  @Override
  public void onTick() {
    for (PlayerProfile profile : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef p = profile.player();
      if (p != null) {
        AdaptApi.scheduler().runEntity(p, () -> pace(p));
      }
    }
  }

  private void pace(PlayerRef p) {
    int level = getActiveLevel(p);
    String name = getId().toString();
    if (level > 0 && usable() && p.isBlocking() && BlockingShields.held(this, p)) {
      if (raised.putIfAbsent(p.uuid(), Boolean.TRUE) == null) {
        GuardFx.cue(this, p, BlockingDeclarations.CUE_GUARDED_STRIDE, FxArgs.EMPTY, FxPriority.GAMEPLAY, FxKind.AESTHETIC,
            p, (FxEmitter fallback) -> fallback.sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.35F, 1.1F));
      }
    } else {
      raised.remove(p.uuid());
    }
    if (GuardFx.grant(p, BlockingDeclarations.KERNEL_STRIDE, usable() ? level : 0)) {
      return;
    }
    if (level > 0 && usable() && p.isBlocking() && BlockingShields.held(this, p)) {
      double boost = (byLevel(getConfig().paceByLevel, level) / BLOCKING_PACE) - 1D;
      AdaptAttributeService.get().apply(p, name, SPEED_SLOT, Attributes.MOVEMENT_SPEED, boost, AttributeOperation.ADD_MULTIPLIED_TOTAL);
      AdaptAttributeService.get().apply(p, name, STEP_SLOT, Attributes.STEP_HEIGHT, getConfig().extraStep, AttributeOperation.ADD_VALUE);
      striding.add(p.uuid());
    } else if (striding.remove(p.uuid())) {
      AdaptAttributeService.get().remove(p, name, SPEED_SLOT, Attributes.MOVEMENT_SPEED);
      AdaptAttributeService.get().remove(p, name, STEP_SLOT, Attributes.STEP_HEIGHT);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("A raised shield slows you far less, and you step up single blocks behind it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your walking speed kept while blocking at levels 1, 2 and 3; vanilla keeps a fifth.", impact = "Higher values move faster behind the shield.")
    double[] paceByLevel = {0.4D, 0.55D, 0.7D};
    @ConfigDoc(value = "Extra step height while blocking, in blocks.", impact = "Higher values climb taller steps.")
    double extraStep = 0.45D;
  }
}
