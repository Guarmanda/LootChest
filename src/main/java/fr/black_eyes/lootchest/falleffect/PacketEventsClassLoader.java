package fr.black_eyes.lootchest.falleffect;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.file.Files;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarInputStream;

import fr.black_eyes.lootchest.Main;

final class PacketEventsClassLoader extends ClassLoader {
    private static final String EMBEDDED_PATH = "META-INF/lootchest-libraries/";
    private static final String BRIDGE_PACKAGE = "fr.black_eyes.lootchest.falleffect.";

    private final Map<String, byte[]> embeddedClasses = new HashMap<>();
    private final Map<String, byte[]> embeddedResources = new HashMap<>();
    private final ClassLoader externalLoader;
    private final ClassLoader pluginLoader;

    PacketEventsClassLoader(ClassLoader pluginLoader, ClassLoader externalLoader) throws IOException {
        super(pluginLoader);
        this.pluginLoader = pluginLoader;
        this.externalLoader = externalLoader;
        if (externalLoader == null) {
            loadEmbeddedLibraries();
        }
    }

    @Override
    protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        Class<?> loaded = findLoadedClass(name);
        if (loaded == null) {
            if (isBridgeClass(name)) {
                loaded = definePluginBridgeClass(name);
            } else if (isPacketLibraryClass(name)) {
                if (externalLoader != null) {
                    loaded = externalLoader.loadClass(name);
                } else if (embeddedClasses.containsKey(name)) {
                    byte[] bytecode = embeddedClasses.get(name);
                    loaded = defineClassWithPackage(name, bytecode);
                } else {
                    loaded = super.loadClass(name, false);
                }
            } else {
                loaded = super.loadClass(name, false);
            }
        }
        if (resolve && loaded.getClassLoader() == this) {
            resolveClass(loaded);
        }
        return loaded;
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        if (isPacketLibraryResource(name)) {
            if (externalLoader != null) {
                InputStream input = externalLoader.getResourceAsStream(name);
                if (input != null) {
                    return input;
                }
            } else {
                byte[] resource = findEmbeddedResource(name);
                if (resource != null) {
                    return new ByteArrayInputStream(resource);
                }
            }
        }
        return super.getResourceAsStream(name);
    }

    @Override
    public URL getResource(String name) {
        if (isPacketLibraryResource(name)) {
            if (externalLoader != null) {
                URL resource = externalLoader.getResource(name);
                if (resource != null) {
                    return resource;
                }
            } else {
                byte[] resource = findEmbeddedResource(name);
                if (resource != null) {
                    try {
                        return new URL("x-embedded", null, 0, name,
                                new EmbeddedResourceHandler(resource));
                    } catch (IOException ignored) {
                        return null;
                    }
                }
            }
        }
        return super.getResource(name);
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        Enumeration<URL> resources = super.getResources(name);
        if (isPacketLibraryResource(name)) {
            if (externalLoader != null) {
                Enumeration<URL> externalResources = externalLoader.getResources(name);
                if (externalResources != null && externalResources.hasMoreElements()) {
                    return externalResources;
                }
            } else {
                URL embeddedResource = getResource(name);
                if (embeddedResource != null && findEmbeddedResource(name) != null) {
                    return new Enumeration<URL>() {
                        private boolean returned;

                        @Override
                        public boolean hasMoreElements() {
                            return !returned;
                        }

                        @Override
                        public URL nextElement() {
                            returned = true;
                            return embeddedResource;
                        }
                    };
                }
            }
        }
        return resources;
    }

    private byte[] findEmbeddedResource(String name) {
        byte[] resource = embeddedResources.get(name);
        if (resource != null || !name.endsWith(".class")) {
            return resource;
        }
        String className = name.substring(0, name.length() - 6).replace('/', '.');
        return embeddedClasses.get(className);
    }

    private boolean isBridgeClass(String name) {
        return (BRIDGE_PACKAGE + "PacketEventsBridge").equals(name)
                || (BRIDGE_PACKAGE + "PacketEventsFallPacket").equals(name)
                || (BRIDGE_PACKAGE + "PacketEventsHologram").equals(name)
                || (BRIDGE_PACKAGE + "PacketEventsPacketSender").equals(name);
    }

    private Class<?> definePluginBridgeClass(String name) throws ClassNotFoundException {
        String resource = name.replace('.', '/') + ".class";
        try (InputStream input = pluginLoader.getResourceAsStream(resource)) {
            if (input == null) {
                throw new ClassNotFoundException(name);
            }
            byte[] bytecode = readAll(input);
            return defineClassWithPackage(name, bytecode);
        } catch (IOException e) {
            throw new ClassNotFoundException(name, e);
        }
    }

    private Class<?> defineClassWithPackage(String name, byte[] bytecode) {
        int packageEnd = name.lastIndexOf('.');
        if (packageEnd > 0) {
            String packageName = name.substring(0, packageEnd);
            if (getPackage(packageName) == null) {
                definePackage(packageName, null, null, null, null, null, null, null);
            }
        }
        return defineClass(name, bytecode, 0, bytecode.length);
    }

    private boolean isPacketLibraryClass(String name) {
        return name.startsWith("com.github.retrooper.packetevents.")
                || name.startsWith("io.github.retrooper.packetevents.")
                || name.startsWith("net.kyori.")
                || name.startsWith("org.jetbrains.");
    }

    private boolean isPacketLibraryResource(String name) {
        return name.startsWith("assets/") || name.startsWith("com/github/retrooper/packetevents/")
                || name.startsWith("io/github/retrooper/packetevents/") || name.startsWith("net/kyori/")
                || name.startsWith("META-INF/services/");
    }

    private void loadEmbeddedLibraries() throws IOException {
        URL location = Main.class.getProtectionDomain().getCodeSource().getLocation();
        if (location == null) {
            return;
        }
        try {
            File source = new File(location.toURI());
            if (source.isFile()) {
                try (JarFile jar = new JarFile(source)) {
                    Enumeration<JarEntry> entries = jar.entries();
                    while (entries.hasMoreElements()) {
                        JarEntry entry = entries.nextElement();
                        if (!entry.isDirectory() && entry.getName().startsWith(EMBEDDED_PATH)
                                && entry.getName().endsWith(".jar")) {
                            try (InputStream input = jar.getInputStream(entry)) {
                                readLibrary(input);
                            }
                        }
                    }
                }
            } else if (source.isDirectory()) {
                File libraries = new File(source, EMBEDDED_PATH);
                File[] jars = libraries.listFiles((directory, name) -> name.endsWith(".jar"));
                if (jars != null) {
                    for (File jar : jars) {
                        try (InputStream input = Files.newInputStream(jar.toPath())) {
                            readLibrary(input);
                        }
                    }
                }
            }
        } catch (URISyntaxException e) {
            throw new IOException("Could not locate LootChest JAR", e);
        }
    }

    private void readLibrary(InputStream input) throws IOException {
        try (JarInputStream jar = new JarInputStream(input)) {
            JarEntry entry;
            while ((entry = jar.getNextJarEntry()) != null) {
                String name = entry.getName();
                if (!entry.isDirectory()) {
                    byte[] data = readAll(jar);
                    if (name.endsWith(".class") && !name.startsWith("META-INF/versions/")) {
                        String className = name.substring(0, name.length() - 6).replace('/', '.');
                        embeddedClasses.putIfAbsent(className, data);
                    } else {
                        embeddedResources.putIfAbsent(name, data);
                    }
                }
            }
        }
    }


    private byte[] readAll(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) != -1) {
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private static class EmbeddedResourceHandler extends URLStreamHandler {
        private final byte[] data;

        EmbeddedResourceHandler(byte[] data) {
            this.data = data;
        }

        @Override
        protected URLConnection openConnection(URL url) {
            return new URLConnection(url) {
                @Override
                public void connect() {
                }

                @Override
                public InputStream getInputStream() {
                    return new ByteArrayInputStream(data);
                }
            };
        }
    }

}