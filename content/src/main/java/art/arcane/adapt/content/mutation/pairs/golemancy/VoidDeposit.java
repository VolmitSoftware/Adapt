package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Golemancy leading Rift, first ability: a golem whose home chest is an ender chest delivers what it carries into your
 * own ender chest, as Easy Enderchest reaches it from anywhere.
 */
public final class VoidDeposit extends PairAbility<VoidDeposit.Config> {
  private static final Id ENDER_CHEST = Id.minecraft("ender_chest");

  public VoidDeposit(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("obsidian"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemsByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (getActiveLevel(e.owner()) > 0 && enderHome(e.golem()) && !e.golem().state().carried().isEmpty()) {
      fire(e.owner(), null, e.at(), false, e.golem());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    PlayerRef owner = use.player();
    if (golem == null || !allowed(owner, golem, byLevel(getConfig().golemsByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    InventoryRef ender = owner.enderChest();
    int moved = 0;
    for (String encoded : List.copyOf(golem.state().carried())) {
      ItemRef item;
      try {
        item = GolemState.decodeItem(encoded);
      } catch (RuntimeException unreadable) {
        continue;
      }
      if (ender.remainingAfterAdd(item) >= item.amount() || !golem.removeCarried(encoded)) {
        break;
      }
      moved++;
      List<ItemRef> leftover = ender.addItem(item.copy());
      if (!leftover.isEmpty()) {
        List<String> carried = new ArrayList<>(golem.state().carried());
        for (ItemRef rest : leftover) {
          carried.add(GolemState.encodeItem(rest));
        }
        golem.setCarriedEncoded(carried);
        break;
      }
    }
    if (moved > 0) {
      cue(golem.entity(), FxCue.of(GolemancyDeclarations.CUE_VOID_RIPPLE), FxPriority.TRANSITION, FxKind.AESTHETIC, owner,
          (FxEmitter emitter) -> emitter.particle(Particles.REVERSE_PORTAL, 12, 0D, 0.6D, 0D, 0.3D, 0.02D).sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.4F, 1.4F));
    }
    return moved > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Whether this golem is among the first few ender chest depositors of its owner. */
  private static boolean allowed(PlayerRef owner, GolemHandle golem, int limit) {
    List<GolemHandle> depositors = Golems.all(owner.uuid()).stream().filter(VoidDeposit::enderHome)
        .sorted(Comparator.comparing((GolemHandle h) -> h.id().toString())).toList();
    int at = depositors.indexOf(golem);
    return at >= 0 && at < limit;
  }

  private static boolean enderHome(GolemHandle golem) {
    GolemAnchor home = golem.state().homeChest();
    WorldRef world = home == null ? null : AdaptApi.platform().host().world(home.world());
    return world != null && ENDER_CHEST.equals(world.blockAt(home.x(), home.y(), home.z()).type());
  }

  @ConfigDescription("Golems whose home chest is an ender chest deliver into your own ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most golems that deliver into your ender chest at levels 1, 2 and 3.", impact = "Higher values let more golems use it.")
    int[] golemsByLevel = {1, 2, 3};
  }
}
