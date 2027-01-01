package art.arcane.adapt.engine.world;

import art.arcane.adapt.util.common.io.Json;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonWriter;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProfileRecorderTest {
  @Test
  void aRecordedObjectBecomesTheTextGsonWrites() {
    Sample sample = new Sample();
    assertThat(recorded(sample, "")).isEqualTo(direct(sample, ""));
    assertThat(recorded(sample, "  ")).isEqualTo(direct(sample, "  "));
  }

  @Test
  void aDocumentLargerThanExpectedKeepsEveryValue() {
    Map<String, double[]> values = new LinkedHashMap<>();
    for (int index = 0; index < 500; index++) {
      values.put("key-" + index, new double[]{index, index + 0.5D});
    }
    assertThat(recorded(values, "")).isEqualTo(direct(values, ""));
  }

  @Test
  void aNumberThatKeepsChangingIsRecordedAsItStood() throws IOException {
    AtomicLong counter = new AtomicLong(5L);
    ProfileRecorder recorder = recorder();
    recorder.beginArray();
    recorder.value((Number) counter);
    recorder.endArray();
    Supplier<String> encoder = recorder.finish("");
    counter.set(9L);
    assertThat(encoder.get()).isEqualTo("[5]");
  }

  @Test
  void nullValuesFollowTheWriterSettingInForceWhenTheyWereWritten() throws IOException {
    ProfileRecorder recorder = recorder();
    recorder.setSerializeNulls(false);
    recorder.beginObject();
    recorder.name("dropped").nullValue();
    recorder.name("list").beginArray().nullValue().endArray();
    recorder.setSerializeNulls(true);
    recorder.name("kept").value((String) null);
    recorder.endObject();
    assertThat(recorder.finish("").get()).isEqualTo("{\"list\":[null],\"kept\":null}");
  }

  @Test
  void malformedDocumentsFailWhileTheyAreRecorded() throws IOException {
    assertThatThrownBy(() -> recorder().name("outside")).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> recorder().beginObject().value(1L)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> recorder().beginObject().endArray()).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> recorder().beginObject().name("dangling").endObject()).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> recorder().value(1L).value(2L)).isInstanceOf(IllegalStateException.class);

    ProfileRecorder open = recorder();
    open.beginObject();
    assertThatThrownBy(() -> open.finish("")).isInstanceOf(IllegalStateException.class);

    Map<String, Double> broken = Map.of("xp", Double.NaN);
    assertThatThrownBy(() -> Json.NORMAL.toJson(broken, Map.class, recorder())).isInstanceOf(IllegalArgumentException.class);
  }

  private static ProfileRecorder recorder() {
    return new ProfileRecorder(new ProfileRecorder.Size(0, 0, 0));
  }

  private static String recorded(Object value, String indent) {
    ProfileRecorder recorder = recorder();
    Json.NORMAL.toJson(value, value.getClass(), recorder);
    return recorder.finish(indent).get();
  }

  private static String direct(Object value, String indent) {
    StringWriter output = new StringWriter();
    JsonWriter writer = new JsonWriter(output);
    writer.setIndent(indent);
    Json.NORMAL.toJson(value, value.getClass(), writer);
    return output.toString();
  }

  private static final class Sample {
    private final String text = "quote \" slash \\ line\n<&='> \u2028 \u96ea \ud83d\ude00";
    private final String absent = null;
    private final long smallest = Long.MIN_VALUE;
    private final int count = 7;
    private final short narrow = -3;
    private final double precise = 0.1D + 0.2D;
    private final double tiny = Double.MIN_VALUE;
    private final float single = 1.1F;
    private final boolean flag = true;
    private final Boolean boxed = Boolean.FALSE;
    private final BigDecimal decimal = new BigDecimal("12345678901234567890.123456789");
    private final UUID id = new UUID(3L, 4L);
    private final TimeUnit unit = TimeUnit.MINUTES;
    private final List<Object> mixed = Arrays.asList(1, null, "two", 3.5D, new ArrayList<>(), new LinkedHashMap<>());
    private final Map<String, Integer> gaps = new LinkedHashMap<>();
    private final JsonElement tree = JsonParser.parseString("{\"deep\":[null,{\"revision\":9007199254740993,\"rate\":1e-7}]}");

    private Sample() {
      gaps.put("present", 1);
      gaps.put("missing", null);
    }
  }
}
