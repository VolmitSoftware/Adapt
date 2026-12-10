package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemFit;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Architect leading Golemancy, first ability: a frost, iron or copper golem you build from blocks you placed wakes
 * already bound to you, as if by Animus Binding. A golem you built takes less damage and is repaired by right
 * clicking it with the block its body is made of.
 */
public final class MasonsGolem extends PairAbility<MasonsGolem.Config> {
  private static final DataKey<String> BUILT_BY = DataKey.adapt("masons-golem-builder", DataCodecs.STRING);
  private static final Set<String> HEADS = Set.of("carved_pumpkin", "jack_o_lantern");
  private final PlacedBlocks heads = new PlacedBlocks(16);

  public MasonsGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageReductionByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().repairByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if ((HEADS.contains(e.block().type().path()) || e.block().type().path().contains("copper_block")
        || e.block().type().path().endsWith("lightning_rod")) && getActiveLevel(e.player()) > 0) {
      heads.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CreatureSpawnEvent e) {
    CreatureSpawnEvent.Reason reason = e.reason();
    if (heads.isEmpty() || (reason != CreatureSpawnEvent.Reason.BUILD_IRONGOLEM && reason != CreatureSpawnEvent.Reason.BUILD_SNOWMAN
        && reason != CreatureSpawnEvent.Reason.BUILD_COPPERGOLEM) || !(e.entity() instanceof MobRef golem)) {
      return;
    }
    PlayerRef builder = builder(e.location());
    if (builder != null && getActiveLevel(builder) > 0) {
      // The golem joins the world only after its spawn event, so it is a valid target from the next tick.
      AdaptApi.scheduler().runAt(e.location(), () -> fire(builder, golem, golem.location(), false), 1L);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof LivingRef golem) || golem.data() == null || !golem.data().has(BUILT_BY)) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(UUID.fromString(golem.data().get(BUILT_BY)));
    int level = owner == null ? 0 : getActiveLevel(owner);
    if (level > 0) {
      e.setDamage(e.damage() * (1D - byLevel(getConfig().damageReductionByLevel, level)));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (!(e.clicked() instanceof LivingRef golem) || golem.data() == null
        || !player.uuid().toString().equals(golem.data().get(BUILT_BY))
        || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef hand = player.inventory().hand(e.hand());
    Id material = material(golem);
    if (hand != null && material != null && material.equals(hand.type()) && golem.health() < golem.maxHealth()) {
      int level = getActiveLevel(player);
      golem.setHealth(Math.min(golem.maxHealth(), golem.health() + (golem.maxHealth() * byLevel(getConfig().repairByLevel, level))));
      hand.setAmount(hand.amount() - 1);
      player.inventory().setHand(e.hand(), hand);
      cue(golem.location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.SEAM_CLOSE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback
          .burst(Particles.HAPPY_VILLAGER, 6, 0.5D)
          .sound(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.8F, 1.0F));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof MobRef golem)) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    golem.data().set(BUILT_BY, owner.uuid().toString());
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    Optional<GolemBody> body = GolemBody.of(golem);
    if (registry.isEmpty() || body.isEmpty()) {
      return Outcome.INSTANT;
    }
    Optional<GolemRegistry.BindBlock> refused = registry.get().bindBlock(owner, golem, body.get(), GolemCoreType.BLANK);
    if (refused.isPresent()) {
      Text reason = refusal(refused.get(), body.get());
      if (reason != null) {
        HudStatus.show(owner, reason.resolve(owner));
      }
      return Outcome.INSTANT;
    }
    registry.get().bind(owner, golem, body.get(), GolemCoreType.BLANK);
    cue(golem.location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.GOLEM_BIND), FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
        .burst(Particles.END_ROD, 10, 0.6D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.8F, 0.8F));
    return Outcome.INSTANT;
  }

  /** Why the built golem did not wake bound, or null when there is nothing to tell. */
  private static @Nullable Text refusal(GolemRegistry.BindBlock block, GolemBody body) {
    return switch (block) {
      case PLAYER_CAP -> Text.key("adapt.golemancy.binding.golem_cap")
          .withMarkup("count", String.valueOf(GolemancyRuntime.settings().hardCapPerPlayer()));
      case CHUNK_CAP -> Text.key("adapt.golemancy.binding.chunk_cap")
          .withMarkup("count", String.valueOf(GolemancyRuntime.settings().maxBoundGolemsPerChunk()));
      case SERVER_CAP -> Text.key("adapt.golemancy.stasis.server_cap");
      case OWNER_DATA_UNAVAILABLE -> Text.key("adapt.golemancy.binding.unavailable");
      case CORE_NOT_ALLOWED -> GolemFit.coreRefusal(body, GolemCoreType.BLANK);
      case ALREADY_BOUND, BODY_MISMATCH -> null;
    };
  }

  private @Nullable PlayerRef builder(Loc at) {
    for (int dy = -1; dy <= 3; dy++) {
      for (int dx = -1; dx <= 1; dx++) {
        for (int dz = -1; dz <= 1; dz++) {
          BlockRef block = at.world().blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          PlacedBlocks.Placement placement = heads.recorded(block);
          if (placement != null && placement.placedWithin(System.currentTimeMillis(), getConfig().buildWindowMillis)) {
            heads.forget(block);
            return AdaptApi.platform().host().player(placement.owner());
          }
        }
      }
    }
    return null;
  }

  private static @Nullable Id material(LivingRef golem) {
    return switch (golem.type().path()) {
      case "iron_golem" -> Id.minecraft("iron_block");
      case "snow_golem" -> Id.minecraft("snow_block");
      case "copper_golem" -> Id.minecraft("copper_block");
      default -> null;
    };
  }

  @ConfigDescription("A golem you build from your own blocks wakes bound to you, tougher and repairable.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of damage a golem you built ignores at levels 1, 2 and 3.", impact = "Higher values make built golems tougher.")
    double[] damageReductionByLevel = {0.1D, 0.15D, 0.25D};
    @ConfigDoc(value = "Share of its health one body block repairs at levels 1, 2 and 3.", impact = "Higher values repair faster.")
    double[] repairByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "How soon after you place the head the golem must form to count as yours, in milliseconds.", impact = "Higher values allow slower builds.")
    long buildWindowMillis = 5_000L;
  }
}
