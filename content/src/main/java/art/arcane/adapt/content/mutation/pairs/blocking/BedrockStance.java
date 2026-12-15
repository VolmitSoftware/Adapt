package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.adaptation.discovery.WorldArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Discovery, third ability: while you hold Bastion Stance, World Armor's bonus from the stone around
 * you is raised. It follows the stance quietly, like World Armor itself.
 */
public final class BedrockStance extends PairAbility<BedrockStance.Config> {
  private static final String SLOT = "bedrock";
  private final WorldArmor stone = new WorldArmor(this, playerState());
  private final Set<UUID> braced = ConcurrentHashMap.newKeySet();

  public BedrockStance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bedrock"));
    requires(DiscoveryArmor.ID);
    setInterval(500);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    braced.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().raiseByLevel, level), 0), 1);
  }

  @Override
  public void onTick() {
    for (PlayerProfile profile : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef p = profile.player();
      if (p != null) {
        AdaptApi.scheduler().runEntity(p, () -> brace(p));
      }
    }
  }

  private void brace(PlayerRef p) {
    DiscoveryArmor worldArmor = PairAbility.owned(DiscoveryArmor.ID, DiscoveryArmor.class);
    int armorLevel = Mutations.workingLevel(worldArmor, p);
    int level = getActiveLevel(p);
    double bonus = level <= 0 || armorLevel <= 0 || !usable() || !ShieldAbility.Guard.inStance(p) ? 0D
        : stone.armorAt(p.location(), armorLevel) * byLevel(getConfig().raiseByLevel, level);
    if (bonus > 0D) {
      AdaptAttributeService.get().apply(p, getId().toString(), SLOT, Attributes.ARMOR, bonus, AttributeOperation.ADD_VALUE);
      if (braced.add(p.uuid())) {
        GuardFx.cue(this, p, BlockingDeclarations.CUE_STONE_FLECKS, GuardFx.args("bonus", bonus), FxPriority.AMBIENT, p,
            (FxEmitter fallback) -> fallback.only(p).ring(Particles.WHITE_ASH, 0.55D, 6, 0.45D));
      }
    } else if (braced.remove(p.uuid())) {
      AdaptAttributeService.get().remove(p, getId().toString(), SLOT, Attributes.ARMOR);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("While you hold Bastion Stance, World Armor's bonus from the stone around you is raised.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of World Armor's bonus added on top in the stance at levels 1, 2 and 3.", impact = "Higher values make the stance tougher near stone.")
    double[] raiseByLevel = {0.5D, 0.75D, 1D};
  }
}
