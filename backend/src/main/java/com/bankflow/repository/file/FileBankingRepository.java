package com.bankflow.repository.file;

import com.bankflow.exception.DataPersistenceException;
import com.bankflow.model.BankingState;
import com.bankflow.model.Ledger;
import com.bankflow.repository.BankingRepository;
import com.bankflow.service.DemoData;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.*;
import java.time.Clock;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class FileBankingRepository implements BankingRepository, AutoCloseable {
    @FunctionalInterface
    interface Committer {
        void replace(Path candidate, Path committed) throws IOException;
    }

    private final ObjectMapper mapper;
    private final Path committed;
    private final Path candidate;
    private final FileLock processLock;
    private final Committer committer;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);
    private BankingState state;
    private boolean closed;

    @Autowired
    public FileBankingRepository(ObjectMapper mapper, Clock clock, @Value("${bankflow.data-dir}") String directory,
            @Value("${bankflow.seed}") boolean seed) {
        this(mapper, Path.of(directory), () -> seed ? DemoData.create(clock.instant()) : BankingState.empty(),
            FileBankingRepository::atomicReplace);
    }

    public FileBankingRepository(ObjectMapper mapper, Path directory, Supplier<BankingState> initial) {
        this(mapper, directory, initial, FileBankingRepository::atomicReplace);
    }

    FileBankingRepository(ObjectMapper mapper, Path directory, Supplier<BankingState> initial, Committer committer) {
        this.mapper = mapper.copy()
            .setDefaultPropertyInclusion(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION.mappedFeature());
        this.committer = committer;
        committed = directory.resolve("banking-state.json");
        candidate = directory.resolve("banking-state.tmp");
        FileChannel channel = null;
        try {
            Files.createDirectories(directory);
            channel = FileChannel.open(directory.resolve("banking-state.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            FileLock acquiredLock = channel.tryLock();
            if (acquiredLock == null) {
                throw new IOException("Banking store is already locked.");
            }
            if (Files.notExists(committed, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.notExists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IOException("Uncommitted first snapshot requires review.");
                }
                state = initial.get();
                state.verify();
                persist(state);
            } else {
                state = this.mapper.readValue(committed.toFile(), BankingState.class);
                state.verify();
                Files.deleteIfExists(candidate);
            }
            processLock = acquiredLock;
        } catch (IOException | RuntimeException failure) {
            release(channel);
            throw new DataPersistenceException("The banking store could not be opened. Existing records were preserved.", failure);
        }
    }

    @Override
    public BankingState read() {
        lock.readLock().lock();
        try {
            requireOpen();
            return state;
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public <T> T update(Function<Ledger, T> operation) {
        lock.writeLock().lock();
        try {
            requireOpen();
            Ledger ledger = new Ledger(state);
            T result = operation.apply(ledger);
            requireOpen();
            BankingState next = ledger.snapshot();
            if (!next.equals(state)) {
                next.verify();
                persist(next);
                state = next;
            }
            return result;
        } finally {
            lock.writeLock().unlock();
        }
    }

    private void requireOpen() {
        if (closed || !processLock.isValid()) {
            throw new DataPersistenceException("The banking store is closed.");
        }
    }

    private void persist(BankingState value) {
        boolean created = false;
        try {
            byte[] bytes = mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(value);
            try (FileChannel channel = FileChannel.open(candidate, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                created = true;
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }
            committer.replace(candidate, committed);
        } catch (IOException | SecurityException failure) {
            if (created) {
                try {
                    Files.deleteIfExists(candidate);
                } catch (IOException | SecurityException cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            throw new DataPersistenceException("Changes could not be saved. The previous committed records are still available.", failure);
        }
    }

    static void atomicReplace(Path candidate, Path committed) throws IOException {
        Files.move(candidate, committed, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    @Override
    @PreDestroy
    public void close() {
        lock.writeLock().lock();
        try {
            if (!closed) {
                closed = true;
                release(processLock.channel());
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    private static void release(FileChannel channel) {
        if (channel != null) {
            try {
                channel.close();
            } catch (IOException ignored) {
                // The operating system also releases the lock when the process exits.
            }
        }
    }
}
