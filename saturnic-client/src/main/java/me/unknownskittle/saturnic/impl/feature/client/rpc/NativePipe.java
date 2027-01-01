package me.unknownskittle.saturnic.impl.feature.client.rpc;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.ptr.IntByReference;

import java.io.IOException;

/**
 * Minimal JNA native bindings for Discord IPC named pipes (Windows) and
 * Unix domain sockets (Linux). Java's standard library does not support either,
 * so JNA is used to keep the implementation cross-platform without JNI.
 */
public final class NativePipe {

    private NativePipe() {}

    /** Windows: CreateFile for named pipe access. */
    public interface Kernel32 extends Library {
        Kernel32 INSTANCE = (Kernel32) Native.load("kernel32", Kernel32.class);

        int GENERIC_READ = 0x80000000;
        int GENERIC_WRITE = 0x40000000;
        int OPEN_EXISTING = 3;
        int FILE_ATTRIBUTE_NORMAL = 0x80;
        int INVALID_HANDLE_VALUE = -1;
        int ERROR_PIPE_BUSY = 231;
        int ERROR_FILE_NOT_FOUND = 2;
        int ERROR_PIPE_CONNECTED = 535;

        int CreateFileW(String lpFileName, int dwDesiredAccess, int dwShareMode,
                        int lpSecurityAttributes, int dwCreationDisposition,
                        int dwFlagsAndAttributes, int hTemplateFile);

        boolean CloseHandle(int hObject);

        boolean WriteFile(int hFile, byte[] lpBuffer, int nNumberOfBytesToWrite,
                          IntByReference lpNumberOfBytesWritten, int lpOverlapped);

        boolean ReadFile(int hFile, byte[] lpBuffer, int nNumberOfBytesToRead,
                         IntByReference lpNumberOfBytesRead, int lpOverlapped);

        int GetLastError();

        boolean WaitNamedPipeW(String lpNamedPipeName, int nTimeout);
    }

    /** Linux: socket API for Unix domain sockets. */
    public interface Libc extends Library {
        Libc INSTANCE = (Libc) Native.load(Platform.isLinux() ? "c" : "libc.so.6", Libc.class);

        int AF_UNIX = 1;
        int SOCK_STREAM = 1;
        int SOL_SOCKET = 1;
        int SO_PEERCRED = 17;

        int socket(int domain, int type, int protocol);

        int connect(int sockfd, byte[] addr, int addrlen);

        int close(int fd);

        int write(int fd, byte[] buf, int count);

        int read(int fd, byte[] buf, int count);

        int getsockopt(int sockfd, int level, int optname, byte[] optval, IntByReference optlen);

        int errno();
    }

    /** Open a Windows named pipe for read+write. Returns handle or -1 on failure. */
    public static int openWindowsPipe(String pipeName) {
        if (!Platform.isWindows()) return -1;
        int h = Kernel32.INSTANCE.CreateFileW(
                pipeName,
                Kernel32.GENERIC_READ | Kernel32.GENERIC_WRITE,
                0, // no sharing
                0, // default security
                Kernel32.OPEN_EXISTING,
                Kernel32.FILE_ATTRIBUTE_NORMAL,
                0 // no template
        );
        return h;
    }

    /** Close a Windows pipe handle. */
    public static boolean closeWindowsPipe(int handle) {
        if (!Platform.isWindows()) return false;
        return Kernel32.INSTANCE.CloseHandle(handle);
    }

    /** Write to a Windows pipe. Returns bytes written or -1 on failure. */
    public static int writeWindowsPipe(int handle, byte[] data) {
        if (!Platform.isWindows()) return -1;
        IntByReference written = new IntByReference();
        boolean ok = Kernel32.INSTANCE.WriteFile(handle, data, data.length, written, 0);
        return ok ? written.getValue() : -1;
    }

    /** Read from a Windows pipe. Returns bytes read or -1 on failure. */
    public static int readWindowsPipe(int handle, byte[] buf) {
        if (!Platform.isWindows()) return -1;
        IntByReference read = new IntByReference();
        boolean ok = Kernel32.INSTANCE.ReadFile(handle, buf, buf.length, read, 0);
        return ok ? read.getValue() : -1;
    }

    /** Open a Linux Unix domain socket and connect to the given path. Returns fd or -1. */
    public static int openUnixSocket(String path) {
        if (!Platform.isLinux()) return -1;
        int fd = Libc.INSTANCE.socket(Libc.AF_UNIX, Libc.SOCK_STREAM, 0);
        if (fd < 0) return -1;

        // Build sockaddr_un: family(AF_UNIX) + path
        byte[] pathBytes = path.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int addrLen = 2 + pathBytes.length + 1; // family(2) + path + null
        byte[] addr = new byte[addrLen];
        addr[0] = 1; // AF_UNIX = 1 (low byte)
        addr[1] = 0; // high byte
        System.arraycopy(pathBytes, 0, addr, 2, pathBytes.length);

        int rc = Libc.INSTANCE.connect(fd, addr, addrLen);
        if (rc < 0) {
            Libc.INSTANCE.close(fd);
            return -1;
        }
        return fd;
    }

    /** Close a Unix socket fd. */
    public static boolean closeUnixSocket(int fd) {
        if (!Platform.isLinux()) return false;
        return Libc.INSTANCE.close(fd) == 0;
    }

    /** Write to a Unix socket fd. Returns bytes written or -1. */
    public static int writeUnixSocket(int fd, byte[] data) {
        if (!Platform.isLinux()) return -1;
        return Libc.INSTANCE.write(fd, data, data.length);
    }

    /** Read from a Unix socket fd. Returns bytes read or -1. */
    public static int readUnixSocket(int fd, byte[] buf) {
        if (!Platform.isLinux()) return -1;
        return Libc.INSTANCE.read(fd, buf, buf.length);
    }

    /** Last errno value (Linux). */
    public static int errno() {
        return Platform.isLinux() ? Libc.INSTANCE.errno() : Kernel32.INSTANCE.GetLastError();
    }
}
