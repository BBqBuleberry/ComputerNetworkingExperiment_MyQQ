package myqq.tests;

import myqq.common.Json;
import myqq.cs.shared.LengthFramedIO;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Unit tests for the dependency-free JSON codec and TCP frame boundary. */
final class JsonUnitTest {
    private JsonUnitTest() {
    }

    static void runAll() {
        TestSupport.section("JSON 与报文边界");

        TestSupport.run("JSON：中文、引号、换行、反斜杠、表情往返一致", new TestSupport.TestBody() {
            @Override
            public void run() {
                Map<String, Object> original = new LinkedHashMap<String, Object>();
                original.put("text", "你好，\"同学\"！\n第二行\t反斜杠\\路径 😀");
                original.put("number", 1001L);
                original.put("negative", -42L);
                original.put("flag", Boolean.TRUE);
                original.put("nothing", null);
                original.put("array", Arrays.<Object>asList("一", 2L, Boolean.FALSE));
                String encoded = Json.stringify(original);
                TestSupport.check(encoded.contains("你好"), "普通中文应原样写入 UTF-8 JSON，而不是转成乱码");
                TestSupport.check(encoded.contains("😀"), "表情应保留为 UTF-8 字符");
                Map<String, Object> decoded = Json.parseObject(encoded);
                TestSupport.equal(original.get("text"), decoded.get("text"), "特殊字符往返");
                TestSupport.equal(1001L, decoded.get("number"), "整数解析为 Long");
                TestSupport.equal(Long.valueOf(-42L), decoded.get("negative"), "负数解析");
                TestSupport.equal(Boolean.TRUE, decoded.get("flag"), "布尔值");
                TestSupport.check(decoded.containsKey("nothing") && decoded.get("nothing") == null, "null 字段应保留");
                TestSupport.equal(3, ((List<?>) decoded.get("array")).size(), "数组长度");
            }
        });

        TestSupport.run("JSON：读取标准转义与嵌套对象", new TestSupport.TestBody() {
            @Override
            public void run() {
                Map<String, Object> map = Json.parseObject(
                        " { \"a\" : 1, \"b\" : [true, null, \"x\\u4e2d\\n\\\"y\\\"\"], \"c\": {\"k\":\"v\"} } ");
                TestSupport.equal(1L, map.get("a"), "数字");
                List<?> list = (List<?>) map.get("b");
                TestSupport.equal(Boolean.TRUE, list.get(0), "数组 true");
                TestSupport.equal(null, list.get(1), "数组 null");
                TestSupport.equal("x中\n\"y\"", list.get(2), "Unicode 与转义");
                TestSupport.equal("v", Json.parseObject("{\"k\":\"v\"}").get("k"), "嵌套对象");
            }
        });

        TestSupport.run("JSON：非法输入被拒绝（不吞掉协议错误）", new TestSupport.TestBody() {
            @Override
            public void run() {
                String[] invalid = {
                        "{\"a\":1,}", "[1,2,]", "{\"a\":1} extra", "{\"a\":01}", "{\"a\":\"bad\ncontrol\"}",
                        "{\"a\":\"\\u12G4\"}", "{\"a\":", "{a:1}", "{\"a\":NaN}", "["
                };
                for (String text : invalid) {
                    try {
                        Json.parse(text);
                        throw new AssertionError("应拒绝非法 JSON: " + text);
                    } catch (Json.JsonException expected) {
                        // expected
                    }
                }
                try {
                    Json.stringify(Double.NaN);
                    throw new AssertionError("NaN 不能写入 JSON");
                } catch (IllegalArgumentException expected) {
                    // expected
                }
            }
        });

        TestSupport.run("长度前缀 JSON 帧：同一流连续多帧不粘包/不漏帧", new TestSupport.TestBody() {
            @Override
            public void run() throws Exception {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                Map<String, Object> one = new LinkedHashMap<String, Object>();
                one.put("id", 1L);
                one.put("text", "第一帧");
                Map<String, Object> two = new LinkedHashMap<String, Object>();
                two.put("id", 2L);
                two.put("text", "second frame");
                LengthFramedIO.writeFrame(bytes, one);
                LengthFramedIO.writeFrame(bytes, two);
                ByteArrayInputStream in = new ByteArrayInputStream(bytes.toByteArray());
                Map<String, Object> readOne = LengthFramedIO.readFrame(in);
                Map<String, Object> readTwo = LengthFramedIO.readFrame(in);
                TestSupport.equal("第一帧", readOne.get("text"), "第一帧");
                TestSupport.equal("second frame", readTwo.get("text"), "第二帧");
                TestSupport.equal(null, LengthFramedIO.readFrame(in), "流结束返回 null");
            }
        });

        TestSupport.run("长度前缀 JSON 帧：0/负数/超长/截断均抛 IOException", new TestSupport.TestBody() {
            @Override
            public void run() {
                byte[][] bad = {
                        new byte[]{0, 0, 0, 0},
                        new byte[]{(byte) 255, (byte) 255, (byte) 255, (byte) 255},
                        new byte[]{0, 1, 0, 1, '{'},
                        new byte[]{0, 0, 0, 20, '{', '}'}
                };
                for (byte[] payload : bad) {
                    try {
                        LengthFramedIO.readFrame(new ByteArrayInputStream(payload));
                        throw new AssertionError("非法帧应抛 IOException");
                    } catch (IOException expected) {
                        // expected
                    }
                }
            }
        });

        TestSupport.run("JSON：超长嵌套深度保护", new TestSupport.TestBody() {
            @Override
            public void run() {
                StringBuilder deep = new StringBuilder();
                for (int i = 0; i < 60; i++) {
                    deep.append('[');
                }
                for (int i = 0; i < 60; i++) {
                    deep.append(']');
                }
                try {
                    Json.parse(deep.toString());
                    throw new AssertionError("过深嵌套应被拒绝");
                } catch (Json.JsonException expected) {
                    // expected
                }
            }
        });
    }
}
