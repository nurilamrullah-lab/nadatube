package com.nadatube.app.update

import androidx.core.content.FileProvider

/** Own subclass so the update provider cannot clash with a library's FileProvider declaration. */
class UpdateFileProvider : FileProvider()
