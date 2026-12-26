package net.matsudamper.kmp.activitypub.imagestorage.s3

import net.matsudamper.kmp.activitypub.imagestorage.ImagePath

internal fun ImagePath.toS3ObjectKey(): String = "img/$value"
