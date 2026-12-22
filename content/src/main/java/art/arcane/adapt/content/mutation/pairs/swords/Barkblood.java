package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Swords leading Axes, third ability: every sword kill grows a layer of bark, two hearts of absorption on top of
 * Crescent Guard. Layers stack with the kills, Bark Hide's own log stacks count toward the cap, and every layer falls
 * together a few seconds after the last kill.
 */
public final class Barkblood extends PairAbility<Barkblood.Config> {
  private static final double HEART = 2D;

  private final Map<UUID, Layers> layers = playerState();

  public Barkblood(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stripped_oak_log"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().heartsPerStack, 0), 1);
    statLore(v, byLevel(getConfig().maxStacksByLevel, level), 2);
    statLore(v, Format.duration(getConfig().holdMillis, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || e.entity() instanceof PlayerRef || getActiveLevel(killer) <= 0) {
      return;
    }
    // The engine skips the farm check for a target that is already dead, so the kill is judged here.
    fire(killer, e.entity(), e.entity().location(), Mutations.farmed(killer, e.entity()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int cap = byLevel(getConfig().maxStacksByLevel, use.level());
    Layers held = layers.get(player.uuid());
    int own = held == null ? 0 : held.stacks();
    int room = cap - AxesKit.barkStacks(player) - own;
    if (room <= 0) {
      if (held != null) {
        refresh(player, new Layers(own, held.points()));
      }
      return Outcome.MISSED;
    }
    double added = getConfig().heartsPerStack * HEART;
    refresh(player, new Layers(own + 1, (held == null ? 0D : held.points()) + added));
    // Crescent Guard grants its own absorption on the same kill, so the layer lands a tick later on top of it.
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && !player.isDead()) {
        PairAbsorption.set(this, player, player.absorption() + added);
      }
    }, 1L);
    int stacks = own + 1;
    cue(player.location().add(0D, 1D, 0D), new FxCue(SwordsDeclarations.CUE_BARKBLOOD,
            FxArgs.builder().number("stacks", stacks).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("oak_log"))),
                3 + stacks * 2, 0.3D, 0.6D, 0.3D, 0.1D, 0.02D)
            .sound(Sounds.BLOCK_WOOD_PLACE, 0.4F, 0.8F + 0.1F * stacks));
    return Outcome.QUIET;
  }

  private void refresh(PlayerRef player, Layers fresh) {
    layers.put(player.uuid(), fresh);
    AdaptApi.scheduler().runEntity(player, () -> {
      // At the cap even identical stacks are a fresh grant. Only its own timer can remove it.
      if (layers.get(player.uuid()) == fresh && layers.remove(player.uuid(), fresh) && player.isOnline() && !player.isDead()) {
        PairAbsorption.set(this, player, Math.max(0D, player.absorption() - fresh.points()));
      }
    }, Math.max(1L, (getConfig().holdMillis + 49L) / 50L));
  }

  private record Layers(int stacks, double points) {
  }

  @ConfigDescription("Every sword kill grows a layer of bark: absorption on top of Crescent Guard that falls away after the last kill.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hearts of absorption each kill adds.", impact = "Higher values wrap you in more bark per kill.")
    double heartsPerStack = 2D;
    @ConfigDoc(value = "Most layers at levels 1, 2 and 3, counting Bark Hide's own log stacks.", impact = "Higher values let a long fight build a thicker wall.")
    int[] maxStacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "How long the layers hold after your last kill, in milliseconds.", impact = "Higher values carry the bark longer between kills.")
    long holdMillis = 10_000L;
  }
}
