package ru.playsoftware.j2meloader.cheat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 注入链路的最小验证：改写一个 a.b 类 → 加载 → new → 应当自动登记到 CheatBus，
 * 并且面板能读到、改到它的字段。
 */
@RunWith(RobolectricTestRunner.class)
public class CheatPatcherTest {

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	@Before
	public void setUp() {
		CheatBus.reset();
	}

	@Test
	public void injectedClassRegistersAndFieldsAreWritable() throws Exception {
		File jar = folder.newFile("in.jar");
		writeJar(jar, "a/b", 100);
		File out = folder.newFile("out.jar");

		int patched = CheatPatcher.patch(jar, out, Collections.singletonList("a.b"));
		assertEquals(1, patched);

		try (URLClassLoader loader = new URLClassLoader(new URL[]{out.toURI().toURL()},
				getClass().getClassLoader())) {
			Class<?> type = loader.loadClass("a.b");
			Object instance = type.getDeclaredConstructor().newInstance();
			assertNotNull(instance);
			assertTrue(CheatBus.liveCount("a.b") >= 1);
			assertEquals(instance, CheatBus.instance("a.b", 0));

			List<CheatBus.FieldRow> rows = CheatBus.fields(instance);
			CheatBus.FieldRow gold = null;
			for (CheatBus.FieldRow row : rows) {
				if ("c".equals(row.name)) {
					gold = row;
				}
			}
			assertNotNull(gold);
			assertEquals("100", gold.value);
			assertTrue(gold.editable);
			assertTrue(CheatBus.assign(gold, "9999"));

			Field field = type.getDeclaredField("c");
			field.setAccessible(true);
			assertEquals(9999, field.getInt(instance));
		}
	}

	@Test
	public void unknownClassIsNotPatched() throws Exception {
		File jar = folder.newFile("plain.jar");
		writeJar(jar, "a/c", 10);
		File out = folder.newFile("plain-out.jar");
		assertEquals(0, CheatPatcher.patch(jar, out, Collections.singletonList("a.b")));
	}

	private static void writeJar(File jar, String internalName, int initial) throws Exception {
		ClassWriter cw = new ClassWriter(0);
		cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
		FieldVisitor fv = cw.visitField(Opcodes.ACC_PUBLIC, "c", "I", null, null);
		fv.visitEnd();
		MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
		mv.visitCode();
		mv.visitVarInsn(Opcodes.ALOAD, 0);
		mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
		mv.visitVarInsn(Opcodes.ALOAD, 0);
		mv.visitIntInsn(Opcodes.BIPUSH, initial);
		mv.visitFieldInsn(Opcodes.PUTFIELD, internalName, "c", "I");
		mv.visitInsn(Opcodes.RETURN);
		mv.visitMaxs(2, 1);
		mv.visitEnd();
		cw.visitEnd();
		try (OutputStream os = new FileOutputStream(jar);
			 ZipOutputStream zip = new ZipOutputStream(os)) {
			zip.putNextEntry(new ZipEntry(internalName + ".class"));
			zip.write(cw.toByteArray());
			zip.closeEntry();
		}
	}
}
