package bms.player.beatoraja.play.bga;

import java.nio.file.Path;
import java.util.*;

import bms.model.Layer;
import bms.model.TimeLine;
import bms.player.beatoraja.PixmapResourcePool;
import bms.player.beatoraja.song.SongResource;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;

/**
 * BGIリソース管理用クラス
 *
 * @author exch
 */
public class BGImageProcessor {
	private static final long PREPARE_BUDGET_NANOS = 2_000_000;
	/** Point-in-time summary of BGA image resources. */
	public record MemoryStatistics(int pixmapCount, long estimatedPixmapBytes, int textureCount,
			long estimatedTextureBytes, int songResourceCount) {
	}
	
	public static final String[] pic_extension = { "jpg", "jpeg", "gif", "bmp", "png", "tga" };
	/**
	 * BGイメージ
	 */
	private Pixmap[] bgamap = new Pixmap[1000];
	/**
	 * BGイメージのキャッシュ
	 */
	private final LinkedHashMap<Pixmap, Texture> bgacache = new LinkedHashMap<>(16, 0.75f, true);
	private final int cacheSize;
	private TimeLine[] preparedTimelines;
	private Pixmap[] preparedImages = new Pixmap[0];
	private int preparedCount;
	private boolean preparationStarted;

	private final PixmapResourcePool cache;

	public BGImageProcessor(int size, int maxgen) {
		cacheSize = size;
		cache = new PixmapResourcePool(maxgen) {

			protected Pixmap convert(Pixmap pixmap) {
				int bgasize = Math.max(pixmap.getHeight(), pixmap.getWidth());
				if ( bgasize <=256 ){
					final int fixx = (256 - pixmap.getWidth()) / 2;
					Pixmap fixpixmap = new Pixmap(256, 256, pixmap.getFormat());
					fixpixmap.drawPixmap(pixmap, 0, 0, pixmap.getWidth(), pixmap.getHeight(),
							fixx, 0, pixmap.getWidth(), pixmap.getHeight());
					pixmap.dispose();
					return fixpixmap;
				}
				return pixmap;
			}
		};
	}

	public void put(int id, Path path) {
		Pixmap pixmap = cache.getPixmap(path.toString());
		put(id, pixmap);
	}

	public void put(int id, SongResource resource) {
		Pixmap pixmap = cache.getPixmap(resource);
		put(id, pixmap);
	}

	private void put(int id, Pixmap pixmap) {
		if(id >= bgamap.length) {
			bgamap = Arrays.copyOf(bgamap, Math.max(id + 1, bgamap.length * 2));
		}
		bgamap[id] = pixmap;
	}
	
	public void clear() {
		Arrays.fill(bgamap,  null);
	}
	
	public void disposeOld() {
		cache.disposeOld();
	}

	public MemoryStatistics getMemoryStatistics() {
		PixmapResourcePool.MemoryStatistics pixmaps = cache.getMemoryStatistics();
		int textureCount = 0;
		long textureBytes = 0;
		for (Texture texture : bgacache.values()) {
			textureCount++;
			textureBytes += (long) texture.getWidth() * texture.getHeight() * Integer.BYTES;
		}
		return new MemoryStatistics(pixmaps.pixmapCount(), pixmaps.estimatedNativeBytes(), textureCount,
				textureBytes, pixmaps.songResourceCount());
	}

	/**
	 * BGAの初期データをあらかじめキャッシュする
	 */
	public void prepare(TimeLine[] timelines) {
		while (!prepareStep(timelines)) {
			// Callers outside the loading screen still prepare synchronously.
		}
		preparedCount = 0;
		preparationStarted = false;
	}

	void planPreparation(TimeLine[] timelines) {
		LinkedHashSet<Pixmap> images = new LinkedHashSet<>();
		for (TimeLine tl : timelines) {
			addImage(images, tl.getBGA());
			addImage(images, tl.getLayer());
			for (Layer layer : tl.getEventlayer()) {
				if (layer.event.type == Layer.EventType.MISS && layer.sequence.length > 0) {
					for (Layer.Sequence frame : layer.sequence[0]) {
						addImage(images, frame.id);
					}
				}
			}
			if (images.size() == cacheSize) break;
		}
		preparedImages = images.toArray(Pixmap[]::new);
		preparedCount = 0;
		preparationStarted = false;
		preparedTimelines = timelines;
	}

	private void addImage(Set<Pixmap> images, int id) {
		if (images.size() < cacheSize && id >= 0 && id < bgamap.length && bgamap[id] != null) {
			images.add(bgamap[id]);
		}
	}

	boolean prepareStep(TimeLine[] timelines) {
		if (preparedTimelines != timelines) {
			planPreparation(timelines);
		}
		if (!preparationStarted) {
			preparationStarted = true;
			bgacache.entrySet().removeIf(entry -> {
				if (!entry.getKey().isDisposed()) return false;
				entry.getValue().dispose();
				return true;
			});
			for (Pixmap image : preparedImages) {
				bgacache.get(image);
			}
		}
		long deadline = System.nanoTime() + PREPARE_BUDGET_NANOS;
		while (preparedCount < preparedImages.length) {
			getTexture(preparedImages[preparedCount++]);
			if (System.nanoTime() >= deadline) break;
		}
		return preparedCount == preparedImages.length;
	}

	public Texture getTexture(int id) {
		return id >= 0 && id < bgamap.length && bgamap[id] != null ? getTexture(bgamap[id]) : null;
	}

	private Texture getTexture(Pixmap pixmap) {
		Texture texture = bgacache.get(pixmap);
		if (texture == null) {
			if (bgacache.size() == cacheSize) {
				var entries = bgacache.values().iterator();
				entries.next().dispose();
				entries.remove();
			}
			texture = new Texture(pixmap);
			bgacache.put(pixmap, texture);
		}
		return texture;
	}

	/**
	 * リソースを開放する
	 */
	public void dispose() {
		for (Texture bga : bgacache.values()) {
			bga.dispose();
		}
		bgacache.clear();

		cache.dispose();
	}	
}
