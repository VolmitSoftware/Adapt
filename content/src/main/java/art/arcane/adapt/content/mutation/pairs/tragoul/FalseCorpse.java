package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * TragOul leading Stealth, first ability: a Last Rites save leaves a Shadow Decoy where you fell. The mobs that were
 * hunting you turn on it, and your invisibility holds until you strike or its time cap runs out.
 */
public final class FalseCorpse extends RitesSaveAbility<FalseCorpse.Config> {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  /** Tick each player's invisibility from this ability runs out. */
  private final Map<UUID, Long> hidden = playerState();

  public FalseCorpse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rotten_flesh"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    RitesSaves.Save save = context(RitesSaves.Save.class);
    StealthShadowDecoy decoys = PairAbility.owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
    if (save == null || decoys == null || !decoys.isEnabled()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int ticks = byLevel(getConfig().holdTicksByLevel, use.level());
    EntityRef decoy = DecoyPort.current().available() ? body(player, save.at(), ticks)
        : decoys.spawnDecoy(this, player, ticks, getConfig().pullRadius, (PlayerRef owner) -> {
        });
    if (decoy == null) {
      return Outcome.MISSED;
    }
    if (decoy instanceof LivingRef bait) {
      for (MobRef hunter : save.hunters()) {
        AdaptApi.scheduler().runEntity(hunter, () -> {
          if (hunter.isValid() && !hunter.isDead() && bait.isValid()) {
            hunter.setTarget(bait);
          }
        });
      }
    }
    if (TragoulCues.registered()) {
      player.addEffect(EffectInstance.of(TragOulDeclarations.SPIRIT.id(), getConfig().invisibleCapTicks, 0)
          .withAmbient(true).withParticles(false));
      TragoulCues.layer(player, LayerSpec.of(TragOulDeclarations.LAYER_SPIRIT).forTicks(getConfig().invisibleCapTicks));
    } else {
      player.addEffect(EffectInstance.of(INVISIBILITY, getConfig().invisibleCapTicks, 0).withAmbient(true)
          .withParticles(false));
    }
    hidden.put(player.uuid(), AdaptApi.platform().host().currentTick() + getConfig().invisibleCapTicks);
    return Outcome.lasting(player, ticks);
  }

  /** The registered Shadow Decoy left where the player fell, wearing their gear; null when none could stand. */
  private @Nullable EntityRef body(PlayerRef player, Loc at, int ticks) {
    DecoySpec spec = DecoySpec.builder(AdaptIds.EntityStyles.SHADOW_DECOY).lifetimeTicks(ticks).mimicEquipment().pose(DecoySpec.Pose.FALLEN)
        .lureRadius(getConfig().pullRadius, StealthShadowDecoy.lures(this, player)).build();
    Optional<Decoy> spawned = DecoyPort.current().spawn(player, at, spec);
    return spawned.map(Decoy::entity).orElse(null);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Long until = hidden.remove(player.uuid());
    if (until == null || AdaptApi.platform().host().currentTick() >= until) {
      return;
    }
    if (TragoulCues.registered()) {
      player.removeEffect(TragOulDeclarations.SPIRIT.id());
      TragoulCues.hideLayer(player, TragOulDeclarations.LAYER_SPIRIT);
    } else {
      player.removeEffect(INVISIBILITY);
    }
  }

  @ConfigDescription("A Last Rites save leaves a decoy that holds the hunters while you stay invisible until you strike.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the decoy holds the hunters at levels 1, 2 and 3.", impact = "Higher values keep mobs off you longer.")
    int[] holdTicksByLevel = {40, 60, 100};
    @ConfigDoc(value = "Blocks around the decoy in which mobs turn on it.", impact = "Higher values pull mobs from further away.")
    double pullRadius = 16D;
    @ConfigDoc(value = "Longest the invisibility lasts if you never strike, in ticks.", impact = "Higher values let you stay hidden longer.")
    int invisibleCapTicks = 400;
  }
}
