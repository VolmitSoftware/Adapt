package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRift;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.List;

class ScratchDrainTest {
  @TempDir Path data;

  @Test
  void drain() {
    SignatureBench bench = new SignatureBench(data, List.of(SkillRift.class, SkillChronos.class));
    bench.player.setHealth(14D);
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < 12; i++) {
      sb.append(bench.player.health()).append(' ');
      bench.advance(1);
    }
    System.out.println("DRAIN " + sb + " food=" + bench.player.foodLevel() + " sat=" + bench.player.saturation()
        + " abs=" + bench.player.absorption());
    bench.close();
  }
}
