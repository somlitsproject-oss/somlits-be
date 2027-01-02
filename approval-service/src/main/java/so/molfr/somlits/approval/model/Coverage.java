package so.molfr.somlits.approval.model;

public class Coverage {
    private String typeCode;
    private String tier;
    private String roleCode;
    private String scopeCode;
    private int holders;
    private String problem;

    public Coverage() {
    }

    public Coverage(String typeCode, String tier, String roleCode, String scopeCode, int holders, String problem) {
        this.typeCode = typeCode;
        this.tier = tier;
        this.roleCode = roleCode;
        this.scopeCode = scopeCode;
        this.holders = holders;
        this.problem = problem;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public void setTypeCode(String typeCode) {
        this.typeCode = typeCode;
    }

    public String getTier() {
        return tier;
    }

    public void setTier(String tier) {
        this.tier = tier;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }

    public String getScopeCode() {
        return scopeCode;
    }

    public void setScopeCode(String scopeCode) {
        this.scopeCode = scopeCode;
    }

    public int getHolders() {
        return holders;
    }

    public void setHolders(int holders) {
        this.holders = holders;
    }

    public String getProblem() {
        return problem;
    }

    public void setProblem(String problem) {
        this.problem = problem;
    }
}
