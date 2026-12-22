package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.golemancy.GolemWorkMotion;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The mason's side of Mason's Watch: each tick it takes the lowest queued cells of a site whose owner is online and
 * whose mason is awake, and lays each recorded state back from the mason's stock. A block no stock holds is listed on
 * the owner's status and skipped.
 */
final class MasonsWork {
  private static final float OUTLINE_DUST = 0.6F;
  private static final int OUTLINE_POINTS = 6;
  private final MasonsWatch ability;
  private final Map<String, Map<Id, Integer>> missing = new ConcurrentHashMap<>();
  private final Map<String, Long> reportedAt = new ConcurrentHashMap<>();

  MasonsWork(MasonsWatch ability) {
    this.ability = ability;
  }

  /** The record moment: the site's box traced once in chalk for the owner. */
  void recorded(PlayerRef player, MasonSite site, GolemHandle mason) {
    Vec3 low = new Vec3(site.minX, site.minY, site.minZ);
    Vec3 high = new Vec3(site.maxX + 1D, site.maxY + 1D, site.maxZ + 1D);
    MobRef body = mason.entity();
    body.lookAt(new Loc(body.world(), (low.x() + high.x()) / 2D, low.y(), (low.z() + high.z()) / 2D));
    FxAttach outline = Fx.attachOwn(ability, player, new FxCue(GolemancyDeclarations.CUE_MASONS_WATCH,
        FxArgs.builder().flag("outline", true).vector("min", low).vector("max", high).build()), FxKind.AESTHETIC);
    if (outline.active()) {
      if (!AdaptApi.scheduler().runEntity(player, outline::end, Math.max(1, ability.getConfig().outlineTicks))) {
        outline.end();
      }
      return;
    }
    ParticleSpec chalk = Particles.dust(SkillMaterial.ARCHITECT_CHALK, OUTLINE_DUST);
    for (int corner = 0; corner < 8; corner++) {
      Vec3 from = corner(low, high, corner);
      for (int axis = 0; axis < 3; axis++) {
        if ((corner & (1 << axis)) == 0) {
          Vec3 to = corner(low, high, corner | (1 << axis));
          Fx.now(ability, new Loc(body.world(), from.x(), from.y(), from.z()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
              .only(player).line(chalk, to.x(), to.y(), to.z(), OUTLINE_POINTS);
        }
      }
    }
  }

  void tick(MasonSite site) {
    UUID ownerId = site.ownerId();
    PlayerRef owner = AdaptApi.platform().host().player(ownerId);
    WorldRef world = AdaptApi.platform().host().world(site.worldId());
    int level = owner == null || !owner.isOnline() ? 0 : ability.level(owner);
    GolemHandle mason = level <= 0 || world == null ? null : mason(site);
    if (mason == null || !ability.claimed(site, owner)) {
      return;
    }
    double rate = PairAbility.byLevel(ability.getConfig().rateByLevel, level);
    double budget = ability.budget(site, rate / 20D, Math.max(1D, Math.ceil(rate / 20D)));
    if (budget < 1D || BuildBatches.isRunning(owner)) {
      return;
    }
    GolemStock stock = new GolemStock(ability, owner, mason, world.blockAt((site.minX + site.maxX) / 2,
        site.minY, (site.minZ + site.maxZ) / 2), ability.getConfig().storageRadius, ability.getConfig().shortTicketTicks);
    List<ArchitectPattern.Placement> batch = new ArrayList<>();
    while (batch.size() < (int) budget) {
      int[] cell = site.poll();
      if (cell == null) {
        break;
      }
      BlockStateRef planned = site.planned(cell[0], cell[1], cell[2]);
      BlockRef block = world.blockAt(cell[0], cell[1], cell[2]);
      if (planned == null || !world.isChunkLoaded(cell[0] >> 4, cell[2] >> 4)
          || !(block.isAir() || block.isReplaceable()) || planned.placementItem() == null) {
        continue;
      }
      if (!GolemWorkMotion.walkTo(mason, block, ability.getConfig().masonReach)
          || mason.entity().location().distanceSquared(block.center()) > ability.getConfig().masonReach * ability.getConfig().masonReach) {
        site.requeue(cell[0], cell[1], cell[2]);
        break;
      }
      if (!ability.canBlockPlace(owner, block.location())) {
        continue;
      }
      ItemRef unit = AdaptApi.platform().host().items().create(planned.placementItem());
      if (stock.lack(unit) != GolemStock.Lack.NONE) {
        missing.computeIfAbsent(site.id, (String id) -> new LinkedHashMap<>()).merge(planned.placementItem(), 1, Integer::sum);
        continue;
      }
      batch.add(new ArchitectPattern.Placement(block, planned));
    }
    report(owner, site);
    if (batch.isEmpty()) {
      return;
    }
    ability.spend(site, batch.size());
    lay(owner, mason, stock, batch);
  }

  private void lay(PlayerRef owner, GolemHandle mason, GolemStock stock, List<ArchitectPattern.Placement> batch) {
    BuildBatch.Builder build = BuildBatch.of(ability, owner).limit(batch.size()).pace(batch.size()).payFrom(stock);
    for (ArchitectPattern.Placement placement : batch) {
      build.place(placement.block(), placement.state());
    }
    build.onDone((BuildResult result) -> {
      List<ArchitectPattern.Placement> partners = new ArrayList<>();
      for (BlockRef block : result.blocks()) {
        XpProvenance.recordPlacement(block, owner);
        for (ArchitectPattern.Placement placement : batch) {
          if (placement.block().x() == block.x() && placement.block().y() == block.y() && placement.block().z() == block.z()) {
            settled(owner, block, placement.state());
            ArchitectPattern.Placement partner = ArchitectPattern.partner(placement);
            if (partner != null && (partner.block().isAir() || partner.block().isReplaceable())) {
              partners.add(partner);
            }
          }
        }
      }
      if (!partners.isEmpty()) {
        BuildBatch.Builder halves = BuildBatch.of(ability, owner).free().pace(partners.size())
            .payFrom(GolemStock.PAIRED_HALF);
        for (ArchitectPattern.Placement partner : partners) {
          halves.place(partner.block(), partner.state());
        }
        BuildBatches.startAfter(owner, halves.build());
      }
    });
    if (BuildBatches.start(build.build())) {
      MobRef body = mason.entity();
      body.lookAt(batch.getFirst().block().center());
      body.swingHand(Hand.MAIN_HAND);
    }
  }

  /** Each block settles into place with a puff of its own dust and its vanilla place sound. */
  private void settled(PlayerRef owner, BlockRef block, BlockStateRef state) {
    Id sound = BuilderJob.placeSound(state);
    Fx.cue(ability, block.center(), new FxCue(GolemancyDeclarations.CUE_MASONS_WATCH,
            FxArgs.builder().id("block", state.type()).id("sound", sound).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        owner, fx -> fx.burst(Particles.blockCrack(state), 4, 0.3D).sound(sound, 0.7F, 1.0F));
  }

  /** Lists the blocks no stock held, at most once per report period. */
  private void report(PlayerRef owner, MasonSite site) {
    Map<Id, Integer> lacking = missing.get(site.id);
    long now = System.currentTimeMillis();
    Long last = reportedAt.get(site.id);
    if (lacking == null || lacking.isEmpty() || (last != null && now - last < ability.getConfig().reportTicks * 50L)) {
      return;
    }
    StringJoiner list = new StringJoiner(", ");
    for (Map.Entry<Id, Integer> entry : lacking.entrySet()) {
      list.add(entry.getValue() + " " + entry.getKey().path().replace('_', ' '));
    }
    lacking.clear();
    reportedAt.put(site.id, now);
    HudStatus.show(owner, TextFormat.YELLOW + Text.key(ability.lang("missing")).with("blocks", list.toString()).resolve(owner));
  }

  private static @Nullable GolemHandle mason(MasonSite site) {
    UUID id = site.golemId();
    for (GolemHandle golem : Golems.all(site.ownerId())) {
      if (golem.id().equals(id)) {
        return golem;
      }
    }
    return null;
  }

  private static Vec3 corner(Vec3 low, Vec3 high, int bits) {
    return new Vec3((bits & 1) == 0 ? low.x() : high.x(), (bits & 2) == 0 ? low.y() : high.y(),
        (bits & 4) == 0 ? low.z() : high.z());
  }
}
