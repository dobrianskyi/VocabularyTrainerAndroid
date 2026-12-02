package io.github.dobrianskyi.vocabularytrainer;

import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.mserref.NtStatus;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.mssmb2.SMB2ShareAccess;
import com.hierynomus.mssmb2.SMBApiException;
import com.hierynomus.smbj.SMBClient;
import com.hierynomus.smbj.SmbConfig;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.connection.Connection;
import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.File;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

final class LibraryShare {
    private interface Operation<T> { T run(DiskShare disk) throws Exception; }

    private static <T> T connected(Operation<T> op) throws Exception {
        SmbConfig config = SmbConfig.builder().withTimeout(8, TimeUnit.SECONDS)
                .withSoTimeout(8, TimeUnit.SECONDS).build();
        try (SMBClient client = new SMBClient(config);
             Connection conn = client.connect("192.168.31.44");
             Session session = conn.authenticate(AuthenticationContext.guest());
             DiskShare disk = (DiskShare) session.connectShare("share")) {
            return op.run(disk);
        }
    }

    private static byte[] read(DiskShare disk, String path) throws Exception {
        try (File file = disk.openFile(path, EnumSet.of(AccessMask.FILE_READ_DATA),
                null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null)) {
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            file.read(data);
            return data.toByteArray();
        } catch (SMBApiException e) {
            if (e.getStatus() == NtStatus.STATUS_OBJECT_NAME_NOT_FOUND
                    || e.getStatus() == NtStatus.STATUS_OBJECT_PATH_NOT_FOUND) return null;
            throw e;
        }
    }

    static byte[] read(String folder) throws Exception {
        return connected(disk -> read(disk, folder + "\\library.json"));
    }

    static boolean publish(String folder, byte[] data) throws Exception {
        JSONObject snapshot = new JSONObject(new String(data, StandardCharsets.UTF_8));
        return connected(disk -> {
            try { disk.mkdir(folder); }
            catch (SMBApiException e) {
                if (e.getStatus() != NtStatus.STATUS_OBJECT_NAME_COLLISION) throw e;
            }
            File lock;
            try {
                lock = disk.openFile(folder + "\\sync.lock", EnumSet.of(AccessMask.FILE_READ_DATA),
                        null, Collections.emptySet(), SMB2CreateDisposition.FILE_OPEN_IF, null);
            } catch (SMBApiException e) {
                if (e.getStatus() == NtStatus.STATUS_SHARING_VIOLATION) return false;
                throw e;
            }
            try (File held = lock) {
                String path = folder + "\\library.json";
                byte[] previous = read(disk, path);
                String revision = previous == null ? null :
                        new JSONObject(new String(previous, StandardCharsets.UTF_8)).getString("revision");
                String parent = snapshot.isNull("parent") ? null : snapshot.getString("parent");
                if (!Objects.equals(revision, parent)) return false;
                String temp = folder + "\\" + UUID.randomUUID() + ".tmp";
                try (File file = disk.openFile(temp,
                        EnumSet.of(AccessMask.GENERIC_READ, AccessMask.GENERIC_WRITE, AccessMask.DELETE),
                        null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_CREATE, null)) {
                    boolean published = false;
                    try {
                        try (OutputStream out = file.getOutputStream()) { out.write(data); }
                        file.flush();
                        ByteArrayOutputStream check = new ByteArrayOutputStream(data.length);
                        file.read(check);
                        if (!Arrays.equals(data, check.toByteArray())) throw new java.io.IOException("SMB upload verification failed");
                        file.rename(path, true);
                        published = true;
                    } finally {
                        if (!published) file.deleteOnClose();
                    }
                }
                return true;
            }
        });
    }
}
