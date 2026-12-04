package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Axes, third ability: logs you sneak-place over open air grow your Bark Hide, one stack of
 * absorption for every few logs, so a high timber build keeps a cushion on you.
 */
public final class TimberBrace extends PairAbility<TimberBrace.Config> {
  public static final Id BARK_LAYER = LayerLook.declare(Id.adapt("architect/timber_brace"), LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44));
  private final Map<UUID, Integer> laid = playerState();

  public TimberBrace(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spruce_log"));
    requires(AxeBarkHide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().logsPerStackByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if ((!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_SNEAK_PLACE) ? BindingRoute.down(player, ArchitectDeclarations.BIND_SNEAK_PLACE) : player.isSneaking()) && ItemKinds.isLog(e.block().type()) && e.block().relative(BlockFace.DOWN).isAir()
        && getActiveLevel(player) > 0) {
      AxeBarkHide bark = owned(AxeBarkHide.ID, AxeBarkHide.class);
      if (bark != null && Parents.level(bark, player) > 0) {
        fire(player, null, e.block().center(), false);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int count = laid.getOrDefault(player.uuid(), 0) + 1;
    if (count < byLevel(getConfig().logsPerStackByLevel, use.level())) {
      laid.put(player.uuid(), count);
      return Outcome.MISSED;
    }
    laid.put(player.uuid(), 0);
    double cap = getConfig().absorptionPerStack * getConfig().maxStacks;
    if (player.absorption() >= cap) {
      return Outcome.MISSED;
    }
    PairAbsorption.set(this, player, Math.min(cap, player.absorption() + getConfig().absorptionPerStack));
    LayerPort layers = LayerPort.current();
    if (layers.available()) {
      int stacks = (int) Math.ceil(Math.min(cap, player.absorption() + getConfig().absorptionPerStack)
          / Math.max(0.01D, getConfig().absorptionPerStack));
      layers.show(player, LayerSpec.of(BARK_LAYER).value(stacks));
    }
    cue(player.location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.BARK_THICKEN), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.WAX_ON, 6, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Logs you sneak-place over air grow a Bark Hide cushion of absorption.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Logs placed per stack at levels 1, 2 and 3.", impact = "Lower values grow the cushion faster.")
    int[] logsPerStackByLevel = {4, 3, 2};
    @ConfigDoc(value = "Absorption health each stack gives.", impact = "Higher values give a thicker cushion.")
    double absorptionPerStack = 2D;
    @ConfigDoc(value = "Most stacks kept at once.", impact = "Higher values allow a thicker cushion.")
    int maxStacks = 2;
  }
}
