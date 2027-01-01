package app.ocphotos.update

/**
 * Answers from the repository of the channel the user chose (#116): [stable] (GitHub releases)
 * or [dev] (every build in the F-Droid repository). The channel is read on every call, so a
 * change applies to the next check.
 */
class ChannelUpdateRepository(
    private val channels: UpdateChannelStore,
    private val stable: UpdateRepository,
    private val dev: UpdateRepository,
) : UpdateRepository {

    private suspend fun current(): UpdateRepository =
        when (channels.channel()) {
            UpdateChannel.STABLE -> stable
            UpdateChannel.DEV -> dev
        }

    override suspend fun availableUpdate(installedVersionCode: Long): AppUpdate? =
        current().availableUpdate(installedVersionCode)

    override suspend fun checkNow(installedVersionCode: Long): Result<AppUpdate?> =
        current().checkNow(installedVersionCode)

    override suspend fun skip(release: AppRelease) = current().skip(release)
}
