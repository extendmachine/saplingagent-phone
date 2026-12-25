// The functions of build/ClashCore/libsaplingclash.a (../core/main.go). Text is JSON; every returned
// string must be given to SaplingClashFree. All of them block.
char *SaplingClashPrepare(char *request);
char *SaplingClashRun(void);
char *SaplingClashCall(char *request);
void SaplingClashNetworkChanged(void);
void SaplingClashStop(void);
void SaplingClashFree(char *text);
