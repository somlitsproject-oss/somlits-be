package so.molfr.somlits.auth.client;

/** Where staff numbers (STF-nnnnnn) come from: the ID service. */
public interface StaffNumbers {
    /** The same request key always gives the same number, so a retry wastes none. */
    String next(String requestKey, String issuedBy);
}
