package ru.playsoftware.j2meloader.cheat;

import android.util.Log;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.InputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * 用 ASM 改写 jar 里的 class：在指定类的每个构造器 RETURN 之前插一句
 * {@code CheatBus.attach(this, "类名")}。
 * <p>
 * 只追加指令、不改跳转结构，所以原有的 StackMapTable 仍然有效，只重算 max stack。
 */
public final class CheatPatcher {

	private static final String TAG = "CheatPatcher";
	private static final String BUS = "ru/playsoftware/j2meloader/cheat/CheatBus";
	private static final String DOT = "(Ljava/lang/Object;Ljava/lang/String;)V";

	private CheatPatcher() {
	}

	/** 改写 inJar，输出到 outJar；返回真正被注入的类数 */
	public static int patch(File inJar, File outJar, Collection<String> classNames) throws IOException {
		Set<String> wanted = new HashSet<>();
		for (String name : classNames) {
			if (name == null) {
				continue;
			}
			String trimmed = name.trim();
			if (trimmed.isEmpty()) {
				continue;
			}
			wanted.add(trimmed.replace('/', '.'));
		}
		int patched = 0;
		try (ZipFile zip = new ZipFile(inJar);
			 ZipOutputStream out = new ZipOutputStream(new FileOutputStream(outJar))) {
			Enumeration<? extends ZipEntry> entries = zip.entries();
			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();
				String name = entry.getName();
				if (entry.isDirectory()) {
					continue;
				}
				byte[] bytes;
				try (InputStream in = zip.getInputStream(entry)) {
					bytes = readAll(in);
				}
				if (name.endsWith(".class")) {
					String dotName = name.substring(0, name.length() - 6).replace('/', '.');
					boolean attach = wanted.contains(dotName) && !dotName.contains("$");
					byte[] rewritten = rewrite(bytes, dotName, attach);
					if (rewritten != null) {
						bytes = rewritten;
						if (attach) {
							patched++;
							Log.d(TAG, "injected " + dotName);
						}
					}
				}
				ZipEntry copy = new ZipEntry(name);
				out.putNextEntry(copy);
				out.write(bytes);
				out.closeEntry();
			}
		}
		return patched;
	}

	/** 列出一个 jar 里所有可注入的顶层类（排除内部类、排除 java/*） */
	public static List<String> listClasses(File jar) {
		List<String> result = new ArrayList<>();
		if (jar == null || !jar.isFile()) {
			return result;
		}
		try (ZipFile zip = new ZipFile(jar)) {
			Enumeration<? extends ZipEntry> entries = zip.entries();
			while (entries.hasMoreElements()) {
				String name = entries.nextElement().getName();
				if (!name.endsWith(".class")) {
					continue;
				}
				String dotName = name.substring(0, name.length() - 6).replace('/', '.');
				if (dotName.contains("$") || dotName.startsWith("java.") || dotName.startsWith("javax.")) {
					continue;
				}
				result.add(dotName);
			}
		} catch (IOException e) {
			Log.w(TAG, "listClasses failed", e);
		}
		return result;
	}

	private static byte[] rewrite(byte[] source, String dotName, boolean attach) {
		try {
			ClassReader reader = new ClassReader(source);
			ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
			Injector visitor = new Injector(writer, dotName, attach);
			reader.accept(visitor, 0);
			if (visitor.changed == 0) {
				return null;
			}
			return writer.toByteArray();
		} catch (Throwable e) {
			Log.w(TAG, "rewrite failed: " + dotName, e);
			return null;
		}
	}

	private static byte[] readAll(InputStream in) throws IOException {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		byte[] chunk = new byte[4096];
		int n;
		while ((n = in.read(chunk)) > 0) {
			buffer.write(chunk, 0, n);
		}
		return buffer.toByteArray();
	}

	private static final class Injector extends ClassVisitor {

		private final String className;
		private final boolean attach;
		int changed;

		Injector(ClassVisitor next, String dotName, boolean attach) {
			super(Opcodes.ASM9, next);
			this.className = dotName;
			this.attach = attach;
		}

		@Override
		public MethodVisitor visitMethod(int access, String name, String descriptor,
										 String signature, String[] exceptions) {
			MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
			if (mv == null) {
				return null;
			}
			final boolean injectAttach = attach && "<init>".equals(name);
			return new MethodVisitor(Opcodes.ASM9, mv) {
				@Override
				public void visitInsn(int opcode) {
					if (injectAttach && opcode == Opcodes.RETURN) {
						visitVarInsn(Opcodes.ALOAD, 0);
						visitLdcInsn(className);
						visitMethodInsn(Opcodes.INVOKESTATIC, BUS, "attach", DOT, false);
						changed++;
					}
					super.visitInsn(opcode);
				}

				@Override
				public void visitMethodInsn(int opcode, String owner, String mName,
											String desc, boolean itf) {
					// 把游戏里的 Thread.sleep 换成可控版本，加速齿轮靠它生效
					if (opcode == Opcodes.INVOKESTATIC && "java/lang/Thread".equals(owner)
							&& "sleep".equals(mName)) {
						if ("(J)V".equals(desc)) {
							super.visitMethodInsn(opcode, BUS, "sleep", "(J)V", false);
							changed++;
							return;
						}
						if ("(JI)V".equals(desc)) {
							super.visitMethodInsn(opcode, BUS, "sleep", "(JI)V", false);
							changed++;
							return;
						}
					}
					super.visitMethodInsn(opcode, owner, mName, desc, itf);
				}
			};
		}
	}
}
