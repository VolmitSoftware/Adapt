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
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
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
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Golemancy leading Discovery, third ability: golems standing among stone gain World Armor from the blocks around them. */
public final class StonesetGolems extends PairAbility<StonesetGolems.Config> {
  private static final Id MODIFIER = Id.adapt("stoneset-golems");
  private final WorldArmor armor = new WorldArmor(this, new ConcurrentHashMap<>());
  /** Armored golem bodies by owner. */
  private final Map<UUID, Map<UUID, MobRef>> armored = new ConcurrentHashMap<>();

  public StonesetGolems(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
    requires(DiscoveryArmor.ID);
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
    for (UUID owner : List.copyOf(armored.keySet())) {
      strip(owner);
    }
    super.unregister();
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0) {
      strip(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    strip(e.player().uuid());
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
    if (getActiveLevel(player) <= 0) {
      return;
    }
    if (requirementsMet(player)) {
      fire(player, null, player.location(), false);
    } else {
      strip(player.uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    int worldArmor = Golems.level(DiscoveryArmor.ID, owner);
    double share = byLevel(getConfig().shareByLevel, use.level());
    Map<UUID, MobRef> mine = armored.computeIfAbsent(owner.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    Set<UUID> seen = new HashSet<>();
    int count = 0;
    for (GolemHandle golem : Golems.near(owner, getConfig().radius, (GolemHandle h) -> true)) {
      if (count++ >= getConfig().maxGolems) {
        break;
      }
      MobRef body = golem.entity();
      seen.add(body.uuid());
      double value = worldArmor <= 0 ? 0D : armor.armorAt(body.location(), worldArmor) * share;
      AdaptApi.scheduler().runEntity(body, () -> {
        if (armored.get(owner.uuid()) != mine) {
          return;
        }
        if (value > 0D) {
          body.setTransientModifier(Attributes.ARMOR, new AttributeMod(MODIFIER, value, AttributeOperation.ADD_VALUE));
          if (mine.put(body.uuid(), body) == null) {
            cue(body, FxCue.of(GolemancyDeclarations.CUE_STONE_DRAW), FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter emitter) -> emitter.ring(Particles.WHITE_ASH, 0.9D, 12, 0.1D).chord(Sounds.BLOCK_STONE_HIT, 0.4F, 1.2F, Sounds.BLOCK_STONE_PLACE, 0.6F, 0.7F));
          }
        } else if (mine.remove(body.uuid()) != null) {
          body.removeModifier(Attributes.ARMOR, MODIFIER);
        }
      });
    }
    for (Map.Entry<UUID, MobRef> left : List.copyOf(mine.entrySet())) {
      if (!seen.contains(left.getKey()) && mine.remove(left.getKey(), left.getValue())) {
        MobRef body = left.getValue();
        AdaptApi.scheduler().runEntity(body, () -> body.removeModifier(Attributes.ARMOR, MODIFIER));
      }
    }
    if (mine.isEmpty() && seen.isEmpty()) {
      armored.remove(owner.uuid(), mine);
    }
    return Outcome.MISSED;
  }

  /** Takes the armor off every golem armored for {@code owner}. */
  private void strip(UUID owner) {
    Map<UUID, MobRef> mine = armored.remove(owner);
    if (mine == null) {
      return;
    }
    for (MobRef body : mine.values()) {
      AdaptApi.scheduler().runEntity(body, () -> body.removeModifier(Attributes.ARMOR, MODIFIER));
    }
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
