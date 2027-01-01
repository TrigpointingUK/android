package uk.trigpointing.android.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.Mockito.mock;

import android.widget.ImageView;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicReference;

import uk.trigpointing.android.common.LazyImageLoader.PhotoToLoad;
import uk.trigpointing.android.common.LazyImageLoader.PhotosQueue;

public class PhotosQueueTest {

    @Test
    public void cleanRemovesOnlyTheGivenView() throws Exception {
        ImageView recycled = mock(ImageView.class);
        ImageView other = mock(ImageView.class);
        PhotosQueue queue = new PhotosQueue();
        PhotoToLoad wanted = new PhotoToLoad("b", other);
        queue.push(wanted);
        queue.push(new PhotoToLoad("a", recycled));
        queue.push(new PhotoToLoad("c", recycled));

        queue.Clean(recycled);

        assertSame(wanted, queue.take());
    }

    @Test
    public void newestPhotoIsTakenFirst() throws Exception {
        PhotosQueue queue = new PhotosQueue();
        queue.push(new PhotoToLoad("first", null));
        queue.push(new PhotoToLoad("second", null));

        assertEquals("second", queue.take().url);
        assertEquals("first", queue.take().url);
    }

    /** Scrolling cleans the queue on the UI thread while the loader thread takes from it. */
    @Test(timeout = 30000)
    public void cleanIsSafeWhileTheLoaderTakesPhotos() throws Exception {
        final int photos = 200000;
        PhotosQueue queue = new PhotosQueue();
        ImageView recycled = mock(ImageView.class);
        AtomicReference<Throwable> loaderError = new AtomicReference<>();
        Thread loader = new Thread(() -> {
            try {
                for (int i = 0; i < photos; i++) queue.take();
            } catch (Throwable t) {
                loaderError.set(t);
            }
        });
        loader.start();

        for (int i = 0; i < photos; i++) {
            queue.push(new PhotoToLoad("photo", null));
            queue.Clean(recycled);
        }
        loader.join();

        assertNull(loaderError.get());
    }
}
