package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.adaptation.discovery.WorldArmor;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Golemancy leading Discovery, third ability: golems standing among stone gain World Armor from the blocks around them. */
public final class StonesetGolems extends PairAbility<StonesetGolems.Config> {
  private static final Id MODIFIER = Id.adapt("stoneset-golems");
  private final WorldArmor armor = new WorldArmor(this, new ConcurrentHashMap<>());
  private final Map<UUID, MobRef> armored = new ConcurrentHashMap<>();

  public StonesetGolems(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return !armored.isEmpty() || super.hasTickDemand();
  }

  @Override
  public void unregister() {
    for (MobRef body : armored.values()) {
      AdaptApi.scheduler().runEntity(body, () -> body.removeModifier(Attributes.ARMOR, MODIFIER));
    }
    armored.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    int worldArmor = Golems.level(DiscoveryArmor.ID, owner);
    double share = byLevel(getConfig().shareByLevel, use.level());
    int count = 0;
    for (GolemHandle golem : Golems.near(owner, getConfig().radius, (GolemHandle h) -> true)) {
      if (count++ >= getConfig().maxGolems) {
        break;
      }
      MobRef body = golem.entity();
      double value = worldArmor <= 0 ? 0D : armor.armorAt(body.location(), worldArmor) * share;
      AdaptApi.scheduler().runEntity(body, () -> {
        if (value > 0D) {
          body.setTransientModifier(Attributes.ARMOR, new AttributeMod(MODIFIER, value, AttributeOperation.ADD_VALUE));
          if (armored.put(body.uuid(), body) == null) {
            cue(body, FxCue.of(GolemancyDeclarations.CUE_STONE_DRAW), FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter ignored) -> {
            });
          }
        } else if (armored.remove(body.uuid()) != null) {
          body.removeModifier(Attributes.ARMOR, MODIFIER);
        }
      });
    }
    return Outcome.MISSED;
  }

  @ConfigDescription("Golems standing among stone and deepslate gain World Armor from the blocks around them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the World Armor you would get at the golem's spot that the golem gets, at levels 1, 2 and 3.", impact = "Higher values armor golems more.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Blocks from you within which your golems are armored.", impact = "Higher values reach golems farther away.")
    double radius = 48D;
    @ConfigDoc(value = "Most golems armored in one pulse.", impact = "Higher values cover bigger groups.")
    int maxGolems = 16;
  }
}
