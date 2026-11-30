from contextlib import ExitStack, closing
from io import BytesIO

from PIL import Image, ImageOps


def reencode_photo(image: Image.Image, *, max_side: int, file_format: str, quality: int) -> bytes:
    with ExitStack() as sources, BytesIO() as output:
        normalized = sources.enter_context(closing(ImageOps.exif_transpose(image)))
        normalized.thumbnail((max_side, max_side), Image.Resampling.LANCZOS)
        if file_format == "JPEG":
            if normalized.mode != "RGB":
                normalized = sources.enter_context(closing(normalized.convert("RGB")))
            normalized.info.clear()
        normalized.save(output, format=file_format, quality=quality)
        return output.getvalue()
